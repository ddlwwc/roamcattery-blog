package com.roamcattery.blog.web;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.roamcattery.blog.config.JwtService;
import com.sun.net.httpserver.HttpServer;
import com.roamcattery.blog.render.MarkdownText;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.Cookie;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:mysql://127.0.0.1:3306/roamcattery_blog_test?createDatabaseIfNotExist=true&useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false",
        "spring.datasource.username=root",
        "spring.datasource.password=123456",
        "spring.sql.init.mode=always",
        "blog.seed-demo=false",
        "blog.admin.password=admin123",
        "blog.page-size=12",
        "blog.upload-dir=target/test-uploads"
})
class BlogHttpTest {

    private static final List<String> THEMES = List.of(
            "classic", "sidebar-left", "sidebar-right", "gallery", "magazine",
            "timeline", "terminal", "midnight", "newspaper", "minimal");

    private static final Map<String, String> GITEE_RESPONSES = new ConcurrentHashMap<>();
    private static final HttpServer GITEE_STUB;
    private static final int GITEE_PORT;

    static {
        try {
            GITEE_STUB = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            GITEE_STUB.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String body = GITEE_RESPONSES.get(path);
                int status = body == null ? 404 : 200;
                byte[] bytes = (body == null ? "{\"message\":\"Not Found\"}" : body)
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            GITEE_STUB.start();
            GITEE_PORT = GITEE_STUB.getAddress().getPort();
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @DynamicPropertySource
    static void giteeProperties(DynamicPropertyRegistry registry) {
        registry.add("blog.gitee.api-base", () -> "http://127.0.0.1:" + GITEE_PORT + "/");
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("DELETE FROM sync_task");
        jdbc.execute("DELETE FROM post_tag");
        jdbc.execute("DELETE FROM tag");
        jdbc.execute("DELETE FROM directory");
        jdbc.execute("DELETE FROM post");
        jdbc.execute("DELETE FROM site_setting WHERE k <> 'jwt.secret'");
        GITEE_RESPONSES.clear();
        writePdfFixture();
    }

    private void writePdfFixture() {
        try {
            Path dir = Path.of("target/test-uploads");
            Files.createDirectories(dir);
            Files.write(dir.resolve("sample.pdf"), "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private long insertPost(String title, String content, String summary, String dirPath,
                            boolean draft, String sourcePath, int hoursAgo) {
        if (dirPath != null && !dirPath.isEmpty()) {
            String prefix = "";
            for (String segment : dirPath.split("/")) {
                prefix = prefix.isEmpty() ? segment : prefix + "/" + segment;
                jdbc.update("INSERT IGNORE INTO directory (path) VALUES (?)", prefix);
            }
        }
        jdbc.update("INSERT INTO post (title, summary, content_md, content_text, kind, source_path, dir_path, draft, published_at) "
                        + "VALUES (?, ?, ?, ?, 'MARKDOWN', ?, ?, ?, DATE_SUB(NOW(), INTERVAL ? HOUR))",
                title, summary, content, MarkdownText.toPlainText(content), sourcePath,
                dirPath == null ? "" : dirPath, draft ? 1 : 0, hoursAgo);
        return jdbc.queryForObject("SELECT MAX(id) FROM post WHERE title = ?", Long.class, title);
    }

    private long insertPdfPost(String title, String dirPath) {
        if (dirPath != null && !dirPath.isEmpty()) {
            jdbc.update("INSERT IGNORE INTO directory (path) VALUES (?)", dirPath);
        }
        jdbc.update("INSERT INTO post (title, summary, content_md, kind, file_path, dir_path, draft, published_at) "
                        + "VALUES (?, 'PDF 文档', '', 'PDF', 'sample.pdf', ?, 0, NOW())",
                title, dirPath == null ? "" : dirPath);
        return jdbc.queryForObject("SELECT MAX(id) FROM post WHERE title = ?", Long.class, title);
    }

    private Cookie loginAdmin() throws Exception {
        MvcResult result = mockMvc.perform(post("/admin/login").param("password", "admin123"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String header = result.getResponse().getHeader("Set-Cookie");
        String token = header.split(";", 2)[0].substring((JwtService.COOKIE_NAME + "=").length());
        return new Cookie(JwtService.COOKIE_NAME, token);
    }

    private String page(String path, Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder request = get(path);
        for (Cookie cookie : cookies) {
            request.cookie(cookie);
        }
        return mockMvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private void setTheme(Cookie admin, String theme) throws Exception {
        mockMvc.perform(post("/admin/themes").cookie(admin).param("theme", theme))
                .andExpect(status().is3xxRedirection());
    }

    private void savePost(Cookie admin, Long id, String title, String content, String summary,
                          String tagNames, String dirPath, String publishedAt) throws Exception {
        MockHttpServletRequestBuilder request = post("/admin/posts/save").cookie(admin)
                .param("title", title)
                .param("summary", summary == null ? "" : summary)
                .param("contentMd", content)
                .param("tagNames", tagNames == null ? "" : tagNames)
                .param("dirPath", dirPath == null ? "" : dirPath)
                .param("publishedAt", publishedAt == null ? "2026-12-29T10:00" : publishedAt);
        if (id != null) {
            request.param("id", String.valueOf(id));
        }
        mockMvc.perform(request).andExpect(status().is3xxRedirection());
    }

    private void batchTag(Cookie admin, List<Long> ids, String tagNames, String operation, String redirect)
            throws Exception {
        MockHttpServletRequestBuilder request = post("/admin/posts/tags/batch").cookie(admin)
                .param("tagNames", tagNames).param("operation", operation)
                .param("redirect", redirect == null ? "/admin" : redirect);
        for (Long id : ids) {
            request.param("postIds", String.valueOf(id));
        }
        mockMvc.perform(request).andExpect(status().is3xxRedirection());
    }

    private String tagPath(String name) {
        return "/tags/" + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private String tagPage(String name, Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder request = get("/tags/{name}", name);
        for (Cookie cookie : cookies) {
            request.cookie(cookie);
        }
        return mockMvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private String searchPage(String q, Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder request = get("/search").param("q", q);
        for (Cookie cookie : cookies) {
            request.cookie(cookie);
        }
        return mockMvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private String searchPage(String q, int page) throws Exception {
        return mockMvc.perform(get("/search").param("q", q).param("page", String.valueOf(page)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String adminSearch(String q, Cookie admin) throws Exception {
        return mockMvc.perform(get("/admin").cookie(admin).param("q", q))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private int occurrences(String text, String needle) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }
        return count;
    }

    @Test
    void themeIsManagedCentrallyAndVisitorSwitchingIsGone() throws Exception {
        Cookie admin = loginAdmin();
        setTheme(admin, "terminal");

        String home = page("/");
        assertTrue(home.contains("/css/themes/terminal.css"));
        assertTrue(home.contains("theme-terminal"));
        assertTrue(home.contains("data-layout=\"terminal\""));
        assertFalse(home.contains("theme-switcher"));

        String oldCookieHome = page("/", new Cookie("blog_theme", "classic"));
        assertTrue(oldCookieHome.contains("/css/themes/terminal.css"));
        assertFalse(oldCookieHome.contains("/css/themes/classic.css"));

        mockMvc.perform(get("/themes")).andExpect(status().isNotFound());
        mockMvc.perform(post("/theme").param("theme", "classic")).andExpect(status().isNotFound());

        mockMvc.perform(get("/admin/themes")).andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/admin/login")));
        mockMvc.perform(get("/admin/themes").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(result -> assertTrue(result.getResponse().getContentAsString().contains("站点主题")));

        mockMvc.perform(post("/admin/themes").cookie(admin).param("theme", "not-a-theme"))
                .andExpect(status().is3xxRedirection());
        assertTrue(page("/").contains("/css/themes/terminal.css"));

        String loginPage = page("/admin/login");
        assertTrue(loginPage.contains("/css/themes/terminal.css"));
        assertTrue(loginPage.contains("theme-terminal"));

        mockMvc.perform(get("/error").accept(MediaType.TEXT_HTML)
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/missing"))
                .andExpect(status().isNotFound())
                .andExpect(result -> {
                    String body = result.getResponse().getContentAsString();
                    assertTrue(body.contains("/css/themes/terminal.css"));
                    assertTrue(body.contains("error-page-body theme-terminal"));
                });
        for (String adminPath : List.of("/admin", "/admin/directories", "/admin/tags", "/admin/themes",
                "/admin/upload", "/admin/sync", "/admin/sync/monitor", "/admin/posts/new")) {
            mockMvc.perform(get(adminPath).cookie(admin)).andExpect(status().isOk())
                    .andExpect(result -> {
                        String body = result.getResponse().getContentAsString();
                        assertTrue(body.contains("/css/themes/terminal.css"), adminPath);
                        assertTrue(body.contains("theme-terminal"), adminPath);
                    });
        }

        jdbc.update("DELETE FROM site_setting WHERE k = 'theme'");
        assertTrue(page("/").contains("/css/themes/classic.css"));
        jdbc.update("INSERT INTO site_setting (k, v) VALUES ('theme', 'bogus') "
                + "ON DUPLICATE KEY UPDATE v = 'bogus'");
        assertTrue(page("/").contains("/css/themes/classic.css"));
    }

    @Test
    void allTenThemesRenderIndependentLayoutsWithTwelvePerPageAndDirFilter() throws Exception {
        for (int i = 1; i <= 13; i++) {
            insertPost(String.format("分页文章%02d", i), "# 内容" + i, "摘要" + i,
                    "Java/基础", false, null, i);
        }
        insertPost("根文章", "# 根", "根摘要", "", false, null, 30);

        Cookie admin = loginAdmin();
        LinkedHashMap<String, String> pages = new LinkedHashMap<>();
        for (String theme : THEMES) {
            setTheme(admin, theme);
            String home = page("/?dir=Java");
            assertTrue(home.contains("/css/themes/" + theme + ".css"), "theme css for " + theme);
            assertTrue(home.contains("class=\"public-page theme-" + theme + "\""), "theme class for " + theme);
            assertTrue(home.contains("data-layout=\"" + theme + "\""), "layout marker for " + theme);
            assertTrue(home.contains("action=\"/search\""), "search form for " + theme);
            assertTrue(home.contains("name=\"q\""), "search input for " + theme);
            assertTrue(home.contains("Java"), "dir filter for " + theme);
            assertEquals(12, occurrences(home, "分页文章"), "page size 12 for " + theme);
            assertFalse(home.contains("根文章"), "dir filter should exclude root post");
            assertTrue(home.contains("下一页"), "pagination next for " + theme);
            assertTrue(home.contains("dir=Java"), "pagination should keep dir for " + theme);
            assertTrue(home.contains("page=2"), "pagination should link to page 2 for " + theme);
            pages.put(theme, home);
        }
        assertEquals(10, pages.values().stream().distinct().count(), "themes should render distinct HTML");

        String page2 = page("/?dir=Java&page=2");
        assertTrue(page2.contains("分页文章"));
        assertEquals(1, occurrences(page2, "分页文章"));
        assertEquals(1, occurrences(page2, "result-card"));

        // PDF rendering on a theme page
        long pdfId = insertPdfPost("PDF 测试文档", "Java/基础");
        String pdfPage = page("/posts/" + pdfId);
        assertTrue(pdfPage.contains("pdf-viewer"));
        assertTrue(pdfPage.contains("/files/" + pdfId));
        mockMvc.perform(get("/files/" + pdfId))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("application/pdf")));
    }

    @Test
    void tagsCanBeEditedManagedBatchedAndValidated() throws Exception {
        long p1 = insertPost("标签文章一", "# 正文", "摘要", "", false, null, 1);
        long p2 = insertPost("标签文章二", "# 正文", "摘要", "", false, null, 2);
        mockMvc.perform(get("/admin/tags")).andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/admin/login")));
        Cookie admin = loginAdmin();

        String editPage = page("/admin/posts/" + p1 + "/edit", admin);
        assertTrue(editPage.contains("name=\"tagNames\""));
        assertTrue(editPage.contains("name=\"dirPath\""));

        savePost(admin, p1, "标签文章一", "# 正文", "摘要", "Java, 后端", "", "2026-12-29T10:00");
        savePost(admin, p2, "标签文章二", "# 正文", "摘要", "java, 后端", "", "2026-12-29T10:00");

        String detail = page("/posts/" + p1);
        assertTrue(detail.contains("/tags/Java"));
        assertTrue(detail.contains(tagPath("后端")));
        assertTrue(page("/tags").contains("Java"));
        assertTrue(page("/tags").contains("后端"));
        Matcher tagCountMatcher = Pattern.compile("(?s)<span>Java</span>\\s*<span class=\"count\">(\\d+)</span>")
                .matcher(page("/tags"));
        assertTrue(tagCountMatcher.find());
        assertEquals("2", tagCountMatcher.group(1));
        String javaTagPage = tagPage("Java");
        assertTrue(javaTagPage.contains("标签文章一"));
        assertTrue(javaTagPage.contains("标签文章二"));
        assertTrue(javaTagPage.contains("data-layout=\"classic\""));
        assertTrue(javaTagPage.contains("result-card"));

        String adminTags = page("/admin/tags", admin);
        assertTrue(adminTags.contains("标签管理"));
        Matcher matcher = Pattern.compile("action=\"/admin/tags/(\\d+)/rename\"").matcher(adminTags);
        assertTrue(matcher.find());
        String javaTagId = matcher.group(1);

        mockMvc.perform(post("/admin/tags/" + javaTagId + "/rename").cookie(admin)
                        .param("name", "Java开发"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/tags/Java")).andExpect(status().isNotFound());
        assertTrue(tagPage("Java开发").contains("标签文章一"));

        mockMvc.perform(post("/admin/tags/" + javaTagId + "/rename").cookie(admin)
                        .param("name", "后端"))
                .andExpect(status().is3xxRedirection());
        assertTrue(page("/admin/tags", admin).contains("Java开发"));

        String tooLong = "标".repeat(31);
        MvcResult longResult = mockMvc.perform(post("/admin/posts/save").cookie(admin)
                        .param("id", String.valueOf(p1))
                        .param("title", "标签文章一").param("contentMd", "# 正文")
                        .param("publishedAt", "2026-12-29T10:00").param("tagNames", tooLong))
                .andExpect(status().isOk()).andReturn();
        assertTrue(longResult.getResponse().getContentAsString().contains("标签名不能超过 30 个字符"));

        batchTag(admin, List.of(p1, p2), "批量标签", "add", "/admin");
        String batchPage = tagPage("批量标签");
        assertTrue(batchPage.contains("标签文章一"));
        assertTrue(batchPage.contains("标签文章二"));
        batchTag(admin, List.of(p1, p2), "批量标签", "remove", "/admin");
        mockMvc.perform(get("/tags/{name}", "批量标签")).andExpect(status().isNotFound());

        MockHttpSession batchErrorSession = new MockHttpSession();
        mockMvc.perform(post("/admin/posts/tags/batch").cookie(admin).session(batchErrorSession)
                        .param("postIds", String.valueOf(p1)).param("tagNames", "   ")
                        .param("operation", "add"))
                .andExpect(status().is3xxRedirection());
        String batchErrorPage = mockMvc.perform(get("/admin").cookie(admin).session(batchErrorSession))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(batchErrorPage.contains("请输入标签名"));

        mockMvc.perform(post("/admin/tags/" + javaTagId + "/delete").cookie(admin))
                .andExpect(status().is3xxRedirection());
        String afterDelete = page("/posts/" + p1);
        assertFalse(afterDelete.contains(tagPath("Java开发")));
        mockMvc.perform(get("/tags/{name}", "Java开发")).andExpect(status().isNotFound());
    }

    @Test
    void publicTagPagesHideDraftsAndShowOnAllThemes() throws Exception {
        long published = insertPost("已发布标签文章", "# 正文", "摘要", "", false, null, 1);
        long draft = insertPost("草稿标签文章", "# 正文", "摘要", "", true, null, 2);
        Cookie admin = loginAdmin();
        savePost(admin, published, "已发布标签文章", "# 正文", "摘要", "发布标签", "", "2026-12-29T10:00");
        savePost(admin, draft, "草稿标签文章", "# 正文", "摘要", "仅草稿标签", "", "2026-12-29T10:00");
        jdbc.update("UPDATE post SET draft = 1 WHERE id = ?", draft);

        String tagsPage = page("/tags");
        assertTrue(tagsPage.contains("发布标签"));
        assertFalse(tagsPage.contains("仅草稿标签"));
        mockMvc.perform(get("/tags/{name}", "仅草稿标签")).andExpect(status().isNotFound());
        mockMvc.perform(get("/tags/{name}", "不存在的标签")).andExpect(status().isNotFound());

        for (String theme : THEMES) {
            setTheme(admin, theme);
            String tagPage = tagPage("发布标签");
            assertTrue(tagPage.contains("/css/themes/" + theme + ".css"));
            assertTrue(tagPage.contains("theme-" + theme));
            assertTrue(tagPage.contains("data-layout=\"" + theme + "\""));
            assertTrue(tagPage.contains("result-card"));
            assertTrue(tagPage.contains("已发布标签文章"));
            assertFalse(tagPage.contains("草稿标签文章"));
            String detail = page("/posts/" + published);
            assertTrue(detail.contains(tagPath("发布标签")));
            String home = page("/");
            assertTrue(home.contains(tagPath("发布标签")), "tag chip on home for " + theme);
        }
    }

    @Test
    void searchSupportsAndSemanticsFieldsPublishedScopeAndLiteralWildcards() throws Exception {
        long a = insertPost("Java 并发实战", "深入 Spring 与线程池", "后端线程池", "", false, null, 1);
        long b = insertPost("前端布局", "包含 Java 片段与 CSS 网格", "CSS 网格", "", false, null, 2);
        long c = insertPost("草稿 Java", "Java 草稿内容", "秘密", "", true, null, 3);
        long d = insertPost("百分号 100% 与 a_b", "通配符字面测试", "特殊字符", "", false, null, 4);
        Cookie admin = loginAdmin();
        savePost(admin, a, "Java 并发实战", "深入 Spring 与线程池", "后端线程池",
                "后端", "", "2026-12-29T09:00");
        savePost(admin, b, "前端布局", "包含 Java 片段与 CSS 网格", "CSS 网格",
                "前端", "", "2026-12-29T08:00");
        savePost(admin, c, "草稿 Java", "Java 草稿内容", "秘密", "后端", "", "2026-12-29T07:00");
        savePost(admin, d, "百分号 100% 与 a_b", "通配符字面测试", "特殊字符",
                "", "", "2026-12-29T06:00");
        // keep c as draft after admin save (admin form save without draft param makes it published)
        jdbc.update("UPDATE post SET draft = 1 WHERE id = ?", c);

        String java = searchPage("Java");
        assertTrue(java.contains("Java 并发实战"));
        assertTrue(java.contains("前端布局"));
        assertFalse(java.contains("草稿 Java"));
        assertTrue(java.contains("data-layout=\"classic\""));
        assertTrue(java.contains("result-card"));
        String lower = searchPage("java");
        assertTrue(lower.contains("Java 并发实战"));
        assertTrue(lower.contains("前端布局"));

        String andQuery = searchPage("Java 后端");
        assertTrue(andQuery.contains("Java 并发实战"));
        assertFalse(andQuery.contains("前端布局"));
        assertFalse(andQuery.contains("草稿 Java"));

        assertTrue(searchPage("线程池").contains("Java 并发实战"));
        assertTrue(searchPage("后端").contains("Java 并发实战"));
        assertFalse(searchPage("后端").contains("草稿 Java"));

        String literal = searchPage("100%");
        assertTrue(literal.contains("百分号 100% 与 a_b"));
        assertFalse(literal.contains("Java 并发实战"));
        String underscore = searchPage("a_b");
        assertTrue(underscore.contains("百分号 100% 与 a_b"));
        assertEquals(1, occurrences(underscore, "百分号 100%"));

        assertTrue(searchPage("").contains("请输入关键词开始搜索"));
        assertTrue(searchPage("不存在的关键词").contains("没有找到相关文章"));

        long plain = insertPost("纯文本搜索测试", "**J**ava 纯文本链接 [点击](https://example.com/hiddenurl)",
                "无关键词摘要", "", false, null, 0);
        savePost(admin, plain, "纯文本搜索测试", "**J**ava 纯文本链接 [点击](https://example.com/hiddenurl)",
                "无关键词摘要", "", "", "2026-12-29T10:00");
        String plainSearch = searchPage("Java");
        assertTrue(plainSearch.contains("纯文本搜索测试"), "plain text extraction should match Java");
        assertFalse(plainSearch.contains("hiddenurl"), "markdown link URL must not be searchable");
        assertFalse(searchPage("hiddenurl").contains("纯文本搜索测试"));
        assertTrue(plainSearch.indexOf("Java 并发实战") < plainSearch.indexOf("前端布局"),
                "results should be ordered by published date descending");
        String fullWidthAnd = searchPage("Java\u3000后端");
        assertTrue(fullWidthAnd.contains("Java 并发实战"));
        assertFalse(fullWidthAnd.contains("前端布局"));

        String adminDraftSearch = adminSearch("草稿", admin);
        assertTrue(adminDraftSearch.contains("草稿 Java"));
        assertTrue(adminSearch("后端", admin).contains("Java 并发实战"));
        assertTrue(adminSearch("后端", admin).contains("草稿 Java"));

        for (int i = 1; i <= 13; i++) {
            insertPost(String.format("分页搜索%02d", i), "# 内容", "摘要", "", false, null, 20 + i);
        }
        String searchPage1 = searchPage("分页搜索");
        assertEquals(12, occurrences(searchPage1, "result-card"));
        assertTrue(searchPage1.contains("下一页"));
        assertTrue(searchPage1.contains("page=2"));
        assertTrue(searchPage1.contains("q="));
        String searchPage2 = searchPage("分页搜索", 2);
        assertEquals(1, occurrences(searchPage2, "result-card"));
        String adminSearchPage1 = adminSearchPage("分页搜索", 1, admin);
        assertEquals(12, occurrences(adminSearchPage1, "name=\"postIds\""));
        assertTrue(adminSearchPage1.contains("page=2"));
        String adminSearchPage2 = adminSearchPage("分页搜索", 2, admin);
        assertEquals(1, occurrences(adminSearchPage2, "name=\"postIds\""));
    }

    @Test
    void directoriesCrudRenameCascadeDeleteRulesAndPublicVisibility() throws Exception {
        long p1 = insertPost("目录文章一", "# 正文", "摘要", "Alpha/Beta", false, null, 1);
        mockMvc.perform(get("/admin/directories")).andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/admin/login")));
        Cookie admin = loginAdmin();

        String tree = page("/admin/directories", admin);
        assertTrue(tree.contains("未分类"));
        assertTrue(tree.contains("Alpha"));
        assertTrue(tree.contains("Alpha/Beta"));
        assertTrue(tree.contains("目录管理"));
        assertTrue(tree.contains("data-dir=\"Alpha/Beta\""));

        mockMvc.perform(post("/admin/directories/create").cookie(admin).param("path", "Empty/Sub"))
                .andExpect(status().is3xxRedirection());
        String afterCreate = page("/admin/directories", admin);
        assertTrue(afterCreate.contains("Empty"));
        assertTrue(afterCreate.contains("Empty/Sub"));
        assertFalse(page("/").contains("Empty/Sub"), "public nav should hide empty directory");

        mockMvc.perform(post("/admin/directories/create").cookie(admin).param("path", "Empty/Sub"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/admin/directories/create").cookie(admin).param("path", "../bad"))
                .andExpect(status().is3xxRedirection());
        assertFalse(page("/admin/directories", admin).contains("../bad"));

        mockMvc.perform(post("/admin/directories/rename").cookie(admin)
                        .param("path", "Alpha").param("newPath", "Gamma"))
                .andExpect(status().is3xxRedirection());
        String renamedTree = page("/admin/directories", admin);
        assertTrue(renamedTree.contains("Gamma/Beta"));
        assertFalse(renamedTree.contains("Alpha/Beta"));
        assertTrue(page("/admin/directories?dir=Gamma/Beta", admin).contains("目录文章一"));
        assertTrue(page("/posts/" + p1).contains("目录文章一"));

        mockMvc.perform(post("/admin/directories/create").cookie(admin).param("path", "Conflict"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/admin/directories/rename").cookie(admin)
                        .param("path", "Gamma").param("newPath", "Conflict"))
                .andExpect(status().is3xxRedirection());
        String conflictTree = page("/admin/directories", admin);
        assertTrue(conflictTree.contains("Gamma/Beta"));
        assertTrue(conflictTree.contains("Conflict"));
        assertTrue(page("/admin/directories?q=目录文章一", admin).contains("目录文章一"));
        assertFalse(page("/admin/directories?q=目录文章一", admin).contains("该筛选条件下没有文章"));

        mockMvc.perform(post("/admin/directories/delete").cookie(admin).param("path", "Gamma"))
                .andExpect(status().is3xxRedirection());
        assertTrue(page("/admin/directories", admin).contains("Gamma/Beta"));

        mockMvc.perform(post("/admin/directories/delete").cookie(admin).param("path", "Empty/Sub"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/admin/directories/delete").cookie(admin).param("path", "Empty"))
                .andExpect(status().is3xxRedirection());
        String afterDelete = page("/admin/directories", admin);
        assertFalse(afterDelete.contains("Empty/Sub"));
        assertFalse(afterDelete.contains(">Empty<"));
    }

    @Test
    void directoryPageSupportsDragMarkersBatchMoveEditDirAndBatchTags() throws Exception {
        long p1 = insertPost("移动文章一", "# 正文", "摘要", "Alpha/Beta", false, null, 1);
        long p2 = insertPost("移动文章二", "# 正文", "摘要", "Alpha/Beta", false, null, 2);
        long p3 = insertPost("根目录文章", "# 正文", "摘要", "", false, null, 3);
        Cookie admin = loginAdmin();

        String page = page("/admin/directories", admin);
        assertTrue(page.contains("draggable=\"true\""));
        assertTrue(page.contains("data-post-id=\"" + p1 + "\""));
        assertTrue(page.contains("class=\"dir-drop dir-node-link\""));
        assertTrue(page.contains("data-dir=\"Alpha/Beta\""));
        assertTrue(page.contains("data-dir=\"\""));
        assertTrue(page.contains("批量移动选中文章"));
        assertTrue(page.contains("批量打标"));

        mockMvc.perform(post("/admin/directories/create").cookie(admin).param("path", "Target"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/admin/posts/move").cookie(admin)
                        .param("postIds", String.valueOf(p1), String.valueOf(p2))
                        .param("targetDir", "Target").param("redirect", "/admin/directories"))
                .andExpect(status().is3xxRedirection());
        String targetPage = page("/admin/directories?dir=Target", admin);
        assertTrue(targetPage.contains("移动文章一"));
        assertTrue(targetPage.contains("移动文章二"));
        String oldPage = page("/admin/directories?dir=Alpha/Beta", admin);
        assertTrue(oldPage.contains("该筛选条件下没有文章"));
        assertTrue(page("/admin/directories", admin).contains("Alpha/Beta"), "old empty directory should remain");

        mockMvc.perform(post("/admin/posts/move").cookie(admin)
                        .param("postIds", String.valueOf(p1)).param("targetDir", ""))
                .andExpect(status().is3xxRedirection());
        assertTrue(page("/admin/directories?dir=", admin).contains("移动文章一"));

        String editPage = page("/admin/posts/" + p3 + "/edit", admin);
        assertTrue(editPage.contains("name=\"dirPath\""));
        assertTrue(editPage.contains("list=\"directoryList\""));
        mockMvc.perform(post("/admin/posts/save").cookie(admin)
                        .param("id", String.valueOf(p3)).param("title", "根目录文章")
                        .param("summary", "摘要").param("contentMd", "# 正文")
                        .param("publishedAt", "2026-12-29T10:00")
                        .param("tagNames", "").param("dirPath", "Auto/NewDir"))
                .andExpect(status().is3xxRedirection());
        String autoTree = page("/admin/directories", admin);
        assertTrue(autoTree.contains("Auto"));
        assertTrue(autoTree.contains("Auto/NewDir"));
        assertTrue(page("/admin/directories?dir=Auto/NewDir", admin).contains("根目录文章"));

        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/admin/posts/move").cookie(admin).session(session)
                        .param("postIds", String.valueOf(p3), "999999999")
                        .param("targetDir", "").param("redirect", "/admin/directories"))
                .andExpect(status().is3xxRedirection());
        String moveFlash = mockMvc.perform(get("/admin/directories").cookie(admin).session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(moveFlash.contains("成功") || moveFlash.contains("已移动"));
        assertTrue(moveFlash.contains("失败 1 篇"));

        batchTag(admin, List.of(p1, p2), "目录标签", "add", "/admin/directories");
        String tagged = tagPage("目录标签");
        assertTrue(tagged.contains("移动文章一"));
        assertTrue(tagged.contains("移动文章二"));
    }

    @Test
    void uploadMarkdownAndPdfStillWorkAfterThemeAndDirectoryChanges() throws Exception {
        Cookie admin = loginAdmin();
        MockMultipartFile markdown = new MockMultipartFile("files", "上传测试.md", "text/markdown",
                "# 上传标题\n\n上传测试正文".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/admin/upload").file(markdown).cookie(admin))
                .andExpect(status().is3xxRedirection());
        assertTrue(searchPage("上传标题").contains("上传标题"));
        assertTrue(searchPage("上传测试正文").contains("上传标题"));

        MockMultipartFile pdf = new MockMultipartFile("files", "上传文档.pdf", "application/pdf",
                "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/admin/upload").file(pdf).cookie(admin))
                .andExpect(status().is3xxRedirection());
        Long pdfId = jdbc.queryForObject("SELECT id FROM post WHERE title = '上传文档'", Long.class);
        mockMvc.perform(get("/files/" + pdfId)).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("application/pdf")));
        assertTrue(page("/posts/" + pdfId).contains("pdf-viewer"));
        assertTrue(page("/").contains("上传文档"));
    }

    @Test
    void giteeSyncUpdatesExistingContentButKeepsManualDirAndTags() throws Exception {
        String oldContent = "# Old Updated\n\nNew body content";
        String newContent = "# New Note\n\nBrand new content";
        GITEE_RESPONSES.put("/user", "{\"login\":\"tester\"}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/git/trees/master",
                "{\"tree\":[{\"path\":\"Java/Old.md\",\"type\":\"blob\"},"
                        + "{\"path\":\"Java/New.md\",\"type\":\"blob\"}]}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/contents/Java/Old.md",
                "{\"encoding\":\"base64\",\"content\":\""
                        + Base64.getEncoder().encodeToString(oldContent.getBytes(StandardCharsets.UTF_8)) + "\"}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/contents/Java/New.md",
                "{\"encoding\":\"base64\",\"content\":\""
                        + Base64.getEncoder().encodeToString(newContent.getBytes(StandardCharsets.UTF_8)) + "\"}");

        long oldId = insertPost("旧标题", "旧正文", "旧摘要", "MyDir", false,
                "ddlwwc/kb/Java/Old.md", 1);
        Cookie admin = loginAdmin();
        savePost(admin, oldId, "旧标题", "旧正文", "旧摘要", "保留标签", "MyDir", "2026-12-29T10:00");

        mockMvc.perform(post("/admin/sync/config").cookie(admin)
                        .param("repo", "ddlwwc/kb").param("branch", "master").param("path", "")
                        .param("clientId", "").param("clientSecret", ""))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/admin/gitee/token").cookie(admin).param("token", "stub-token"))
                .andExpect(status().is3xxRedirection());

        MvcResult start = mockMvc.perform(post("/admin/sync").cookie(admin))
                .andExpect(status().is3xxRedirection()).andReturn();
        String location = start.getResponse().getRedirectedUrl();
        Matcher matcher = Pattern.compile("task=([0-9a-f]+)").matcher(location == null ? "" : location);
        assertTrue(matcher.find(), "task id in redirect: " + location);
        String taskId = matcher.group(1);

        String statusJson = "";
        for (int i = 0; i < 200; i++) {
            statusJson = page("/admin/sync/tasks/" + taskId, admin);
            if (statusJson.contains("\"running\":false")) {
                break;
            }
            Thread.sleep(100);
        }
        assertTrue(statusJson.contains("\"running\":false"), "sync should finish: " + statusJson);
        assertTrue(statusJson.contains("\"failed\":0"), "sync should not fail: " + statusJson);

        String oldPage = page("/posts/" + oldId);
        assertTrue(oldPage.contains("Old Updated"));
        assertTrue(oldPage.contains("New body content"));
        assertTrue(oldPage.contains(tagPath("保留标签")));
        assertTrue(tagPage("保留标签").contains("Old Updated"));
        assertTrue(page("/admin/directories?dir=MyDir", admin).contains("Old Updated"));

        String searchJson = searchPage("New Note");
        assertTrue(searchJson.contains("New Note"));
        Matcher idMatcher = Pattern.compile("href=\"/posts/(\\d+)\"").matcher(searchJson);
        assertTrue(idMatcher.find());
        long newId = Long.parseLong(idMatcher.group(1));
        String newPage = page("/posts/" + newId);
        assertTrue(newPage.contains("New Note"));
        assertFalse(newPage.contains("post-tags"), "new synced post should have no tags");
        String dirs = page("/admin/directories", admin);
        assertTrue(dirs.contains("Java"));
        assertTrue(page("/admin/directories?dir=Java", admin).contains("New Note"));
    }

    private String adminSearchPage(String q, int page, Cookie admin) throws Exception {
        return mockMvc.perform(get("/admin").cookie(admin).param("q", q)
                        .param("page", String.valueOf(page)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String runSyncToCompletion(Cookie admin) throws Exception {
        MvcResult start = mockMvc.perform(post("/admin/sync").cookie(admin))
                .andExpect(status().is3xxRedirection()).andReturn();
        String location = start.getResponse().getRedirectedUrl();
        Matcher matcher = Pattern.compile("task=([0-9a-f]+)").matcher(location == null ? "" : location);
        assertTrue(matcher.find(), "task id in redirect: " + location);
        String taskId = matcher.group(1);
        String statusJson = "";
        for (int i = 0; i < 200; i++) {
            statusJson = page("/admin/sync/tasks/" + taskId, admin);
            if (statusJson.contains("\"running\":false")) {
                break;
            }
            Thread.sleep(100);
        }
        assertTrue(statusJson.contains("\"running\":false"), "sync should finish: " + statusJson);
        return statusJson;
    }

    @Test
    void emptyStateAndNoDirectoryTreeRenderAcrossAllThemes() throws Exception {
        Cookie admin = loginAdmin();
        assertTrue(page("/tags").contains("还没有任何标签"));
        assertTrue(searchPage("").contains("请输入关键词开始搜索"));
        assertTrue(searchPage("不存在的关键词").contains("没有找到相关文章"));
        for (String theme : THEMES) {
            setTheme(admin, theme);
            String home = page("/");
            assertTrue(home.contains("/css/themes/" + theme + ".css"), theme);
            assertTrue(home.contains("theme-" + theme), theme);
            assertTrue(home.contains("data-layout=\"" + theme + "\""), theme);
            assertTrue(home.contains("action=\"/search\""), theme);
            assertTrue(home.contains("还没有文章"), "empty state for " + theme);
            assertFalse(home.contains("page=2"), "no pagination for " + theme);
            assertTrue(page("/?dir=Missing/Dir").contains("该目录下还没有文章"), "dir empty for " + theme);
        }
        insertPost("唯一文章", "# 正文", "摘要", "Solo", false, null, 1);
        assertTrue(page("/?page=2").contains("还没有文章"));
        assertTrue(page("/?dir=Solo").contains("唯一文章"));
        assertFalse(page("/?dir=Solo").contains("page=2"));
    }

    @Test
    void tagNamesWithSpecialCharactersProduceAccessibleLinks() throws Exception {
        long post = insertPost("特殊标签文章", "# 正文", "摘要", "", false, null, 1);
        Cookie admin = loginAdmin();
        savePost(admin, post, "特殊标签文章", "# 正文", "摘要",
                "C++, 后端  开发, R&D, 100%, #热点, 团队/项目, x+y", "", "2026-12-29T10:00");

        String detail = page("/posts/" + post);
        assertTrue(detail.contains(">后端 开发</a>"), "inner whitespace should be collapsed");
        assertFalse(detail.contains("后端  开发"));
        Set<String> hrefs = new LinkedHashSet<>();
        Matcher matcher = Pattern.compile("href=\"(/tags/[^\"]+)\"").matcher(detail);
        while (matcher.find()) {
            hrefs.add(matcher.group(1).replace("&amp;", "&"));
        }
        assertEquals(7, hrefs.size(), "all tag links: " + hrefs);
        for (String href : hrefs) {
            mockMvc.perform(get(URI.create(href)))
                    .andExpect(status().isOk())
                    .andExpect(result -> assertTrue(
                            result.getResponse().getContentAsString().contains("特殊标签文章"), href));
        }
        assertTrue(page("/tags").contains("团队/项目"));
    }

    @Test
    void publicTagPagePaginatesTwelvePerPageAndTagsAreSortedByName() throws Exception {
        Cookie admin = loginAdmin();
        for (int i = 1; i <= 13; i++) {
            String title = String.format("标签分页%02d", i);
            long id = insertPost(title, "# 内容" + i, "摘要", "", false, null, i);
            savePost(admin, id, title, "# 内容" + i, "摘要", "分页标签", "", "2026-12-29T10:00");
        }
        long draft = insertPost("标签分页草稿", "# 内容", "摘要", "", false, null, 20);
        savePost(admin, draft, "标签分页草稿", "# 内容", "摘要", "分页标签", "", "2026-12-29T10:00");
        jdbc.update("UPDATE post SET draft = 1 WHERE id = ?", draft);
        long sortingPost = insertPost("标签排序文章", "# 内容", "摘要", "", false, null, 30);
        savePost(admin, sortingPost, "标签排序文章", "# 内容", "摘要", "zeta, Alpha", "", "2026-12-29T10:00");

        String tagsPage = page("/tags");
        int alphaIndex = tagsPage.indexOf(">Alpha<");
        int zetaIndex = tagsPage.indexOf(">zeta<");
        assertTrue(alphaIndex > 0 && zetaIndex > 0);
        assertTrue(alphaIndex < zetaIndex, "/tags should be ordered by name");

        String tagPage1 = tagPage("分页标签");
        assertEquals(12, occurrences(tagPage1, "result-card"));
        assertTrue(tagPage1.contains("下一页"));
        assertTrue(tagPage1.contains("page=2"));
        assertFalse(tagPage1.contains("标签分页草稿"));
        String tagPage2 = mockMvc.perform(get("/tags/{name}", "分页标签").param("page", "2"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertEquals(1, occurrences(tagPage2, "result-card"));
        assertTrue(tagPage2.contains("标签分页01"));
        assertFalse(tagPage2.contains("标签分页草稿"));
    }

    @Test
    void giteeSyncKeepsDraftAndPdfUntouchedAndBackfillsNestedDirectories() throws Exception {
        String existingContent = "# Draft Updated\n\nUpdated draft body";
        String newContent = "# Deep Note\n\nNested sync content";
        GITEE_RESPONSES.put("/user", "{\"login\":\"tester\"}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/git/trees/master",
                "{\"tree\":[{\"path\":\"Deep/Level/Note.md\",\"type\":\"blob\"},"
                        + "{\"path\":\"Drafts/Old.md\",\"type\":\"blob\"}]}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/contents/Deep/Level/Note.md",
                "{\"encoding\":\"base64\",\"content\":\""
                        + Base64.getEncoder().encodeToString(newContent.getBytes(StandardCharsets.UTF_8)) + "\"}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/contents/Drafts/Old.md",
                "{\"encoding\":\"base64\",\"content\":\""
                        + Base64.getEncoder().encodeToString(existingContent.getBytes(StandardCharsets.UTF_8)) + "\"}");

        long draftId = insertPost("旧草稿", "旧正文", "旧摘要", "Mine/Kept", false,
                "ddlwwc/kb/Drafts/Old.md", 1);
        Cookie admin = loginAdmin();
        savePost(admin, draftId, "旧草稿", "旧正文", "旧摘要", "草稿标签", "Mine/Kept", "2026-12-29T10:00");
        jdbc.update("UPDATE post SET draft = 1 WHERE id = ?", draftId);
        long pdfId = insertPdfPost("PDF 不受同步影响", "Docs");

        mockMvc.perform(post("/admin/sync/config").cookie(admin)
                        .param("repo", "ddlwwc/kb").param("branch", "master").param("path", "")
                        .param("clientId", "").param("clientSecret", ""))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/admin/gitee/token").cookie(admin).param("token", "stub-token"))
                .andExpect(status().is3xxRedirection());
        String statusJson = runSyncToCompletion(admin);
        assertTrue(statusJson.contains("\"failed\":0"), "sync should not fail: " + statusJson);

        mockMvc.perform(get("/posts/" + draftId)).andExpect(status().isNotFound());
        String draftEdit = page("/admin/posts/" + draftId + "/edit", admin);
        assertTrue(draftEdit.contains("Draft Updated"));
        assertTrue(draftEdit.contains("Updated draft body"));
        assertTrue(draftEdit.contains("checked=\"checked\""), "draft state should be preserved");
        assertTrue(draftEdit.contains("value=\"Mine/Kept\""), "manual directory should be preserved");
        assertTrue(draftEdit.contains("草稿标签"), "manual tags should be preserved");
        assertTrue(page("/admin/directories?dir=Mine/Kept", admin).contains("Draft Updated"));

        assertTrue(page("/admin/posts/" + pdfId + "/edit", admin).contains("PDF"));
        mockMvc.perform(get("/files/" + pdfId)).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("application/pdf")));
        assertTrue(page("/posts/" + pdfId).contains("pdf-viewer"));
        assertTrue(page("/admin/directories?dir=Docs", admin).contains("PDF 不受同步影响"));

        String newSearch = searchPage("Nested sync content");
        assertTrue(newSearch.contains("Deep Note"));
        Matcher idMatcher = Pattern.compile("href=\"/posts/(\\d+)\"").matcher(newSearch);
        assertTrue(idMatcher.find());
        long newId = Long.parseLong(idMatcher.group(1));
        assertFalse(page("/posts/" + newId).contains("post-tags"), "new synced post should have no tags");
        String dirs = page("/admin/directories", admin);
        assertTrue(dirs.contains("Deep"));
        assertTrue(dirs.contains("Deep/Level"));
        assertTrue(page("/admin/directories?dir=Deep/Level", admin).contains("Deep Note"));
    }
}
