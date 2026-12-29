package com.roamcattery.blog.web;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.roamcattery.blog.config.JwtService;
import com.roamcattery.blog.post.DeletedAtMigrator;
import com.roamcattery.blog.render.MarkdownText;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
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
        "blog.upload-dir=target/test-uploads-trash"
})
class AdminTrashHttpTest {

    private static final Path UPLOAD_DIR = Path.of("target/test-uploads-trash");
    private static final byte[] SAMPLE_PDF = "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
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
    @Autowired
    private DeletedAtMigrator deletedAtMigrator;

    @BeforeEach
    void clean() throws Exception {
        jdbc.execute("DELETE FROM post_tag");
        jdbc.execute("DELETE FROM tag");
        jdbc.execute("DELETE FROM directory");
        jdbc.execute("DELETE FROM post");
        jdbc.execute("DELETE FROM site_setting WHERE k <> 'jwt.secret'");
        GITEE_RESPONSES.clear();
        Files.createDirectories(UPLOAD_DIR);
        try (var stream = Files.list(UPLOAD_DIR)) {
            stream.filter(Files::isRegularFile).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                }
            });
        }
        deletedAtMigrator.run(null);
    }

    private Cookie loginAdmin() throws Exception {
        MvcResult result = mockMvc.perform(post("/admin/login").param("password", "admin123"))
                .andExpect(status().is3xxRedirection()).andReturn();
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
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private void expectStatus(String path, int expected, Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder request = get(path);
        for (Cookie cookie : cookies) {
            request.cookie(cookie);
        }
        mockMvc.perform(request).andExpect(status().is(expected));
    }

    private String searchPage(String q) throws Exception {
        return mockMvc.perform(get("/search").param("q", q))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private long insertPost(String title, String content, String summary, String dirPath,
                            boolean draft, LocalDateTime publishedAt, LocalDateTime scheduledAt,
                            LocalDateTime deletedAt, String sourcePath, String... tags) {
        if (dirPath != null && !dirPath.isEmpty()) {
            String prefix = "";
            for (String segment : dirPath.split("/")) {
                prefix = prefix.isEmpty() ? segment : prefix + "/" + segment;
                jdbc.update("INSERT IGNORE INTO directory (path) VALUES (?)", prefix);
            }
        }
        jdbc.update("INSERT INTO post (title, summary, content_md, content_text, kind, source_path, dir_path, draft, "
                        + "published_at, scheduled_at, deleted_at) VALUES (?, ?, ?, ?, 'MARKDOWN', ?, ?, ?, ?, ?, ?)",
                title, summary, content, MarkdownText.toPlainText(content), sourcePath,
                dirPath == null ? "" : dirPath, draft ? 1 : 0, publishedAt, scheduledAt, deletedAt);
        long id = jdbc.queryForObject("SELECT MAX(id) FROM post WHERE title = ?", Long.class, title);
        tagPost(id, tags);
        return id;
    }

    private long insertPost(String title, String content, String summary, String dirPath,
                            boolean draft, LocalDateTime publishedAt, String... tags) {
        return insertPost(title, content, summary, dirPath, draft, publishedAt, null, null, null, tags);
    }

    private PdfFixture insertPdf(String title, String dirPath, boolean draft, LocalDateTime publishedAt,
                                 LocalDateTime scheduledAt, LocalDateTime deletedAt, String... tags) {
        String storedName = UUID.randomUUID() + ".pdf";
        Path file = UPLOAD_DIR.resolve(storedName);
        try {
            Files.write(file, SAMPLE_PDF);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        jdbc.update("INSERT INTO post (title, summary, content_md, content_text, kind, file_path, dir_path, draft, "
                        + "published_at, scheduled_at, deleted_at) VALUES (?, 'PDF 摘要', '', '', 'PDF', ?, ?, ?, ?, ?, ?)",
                title, storedName, dirPath == null ? "" : dirPath, draft ? 1 : 0, publishedAt, scheduledAt, deletedAt);
        long id = jdbc.queryForObject("SELECT MAX(id) FROM post WHERE title = ?", Long.class, title);
        tagPost(id, tags);
        return new PdfFixture(id, file);
    }

    private void tagPost(long postId, String... tagNames) {
        for (String name : tagNames) {
            jdbc.update("INSERT IGNORE INTO tag (name) VALUES (?)", name);
            Long tagId = jdbc.queryForObject("SELECT id FROM tag WHERE name = ?", Long.class, name);
            jdbc.update("INSERT IGNORE INTO post_tag (post_id, tag_id) VALUES (?, ?)", postId, tagId);
        }
    }

    private void softDelete(Cookie admin, long id) throws Exception {
        mockMvc.perform(post("/admin/posts/" + id + "/delete").cookie(admin))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin"))
                .andExpect(flash().attribute("msg", containsString("回收站")));
    }

    private record PdfFixture(long id, Path file) {
    }

    private static int count(String text, String needle) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }
        return count;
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
                return statusJson;
            }
            Thread.sleep(100);
        }
        assertTrue(statusJson.contains("\"running\":false"), "sync did not finish: " + statusJson);
        return statusJson;
    }

    @Test
    void softDeleteHidesPostEverywhereAndRestoreBringsItBack() throws Exception {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        long p = insertPost("回收站主文章", "## 主文章\n\n回收站正文 keywordalpha", "摘要", "Java/回收",
                false, now.minusHours(2), (LocalDateTime) null, (LocalDateTime) null, (String) null, "回收标签", "共享标签");
        long q = insertPost("相邻已发布文章", "## 相邻\n\n正文", "摘要", "Java/回收",
                false, now.minusHours(1), "共享标签");
        PdfFixture pdf = insertPdf("回收站PDF文章", "资料", false, now.minusHours(3), null, null, "PDF标签");
        Cookie admin = loginAdmin();
        mockMvc.perform(get("/admin/trash"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login"));
        mockMvc.perform(post("/admin/trash/" + p + "/restore"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login"));
        String before = page("/posts/" + p);
        assertTrue(before.contains("回收站主文章"));
        assertTrue(page("/tags/回收标签").contains("回收站主文章"));
        String qBefore = page("/posts/" + q);
        assertTrue(qBefore.contains("回收站主文章"), "neighbor/related should include p before deletion");

        softDelete(admin, p);
        assertTrue(Files.isRegularFile(pdf.file), "pdf fixture exists");
        // admin list/edit/preview/file/delete no longer see the trashed post
        assertFalse(page("/admin", admin).contains("回收站主文章"));
        assertFalse(page("/admin?q=keywordalpha", admin).contains("回收站主文章"));
        expectStatus("/admin/posts/" + p + "/edit", 404, admin);
        expectStatus("/admin/posts/" + p + "/preview", 404, admin);
        expectStatus("/files/" + p, 404);
        mockMvc.perform(post("/admin/posts/" + p + "/delete").cookie(admin)).andExpect(status().isNotFound());

        // recycle bin page
        String trash = page("/admin/trash", admin);
        assertTrue(trash.contains("class=\"admin-sidebar\""));
        assertTrue(trash.contains("href=\"/admin/trash\""));
        assertTrue(Pattern.compile("href=\"/admin/trash\"[^>]*aria-current=\"page\"").matcher(trash).find());
        assertTrue(trash.contains("回收站主文章"));
        assertTrue(trash.contains("已发布"));
        assertTrue(trash.contains("Java/回收"));
        assertTrue(trash.contains("回收标签"));
        assertTrue(trash.contains("共享标签"));
        assertTrue(trash.contains(now.minusHours(2).toLocalDate().toString()), "original publish date");
        assertTrue(Pattern.compile("<td class=\"nowrap\">\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}</td>").matcher(trash).find(),
                "deleted time");
        assertTrue(trash.contains("/admin/trash/" + p + "/restore"));
        assertTrue(trash.contains("/admin/trash/" + p + "/delete"));
        assertTrue(trash.contains("admin-table"));

        // isolated from public and admin daily entries
        assertFalse(page("/").contains("回收站主文章"));
        assertFalse(page("/?dir=Java/回收").contains("回收站主文章"));
        assertFalse(searchPage("keywordalpha").contains("回收站主文章"));
        assertFalse(page("/tags").contains("回收标签"));
        expectStatus("/tags/回收标签", 404);
        String sharedTag = page("/tags/共享标签");
        assertTrue(sharedTag.contains("相邻已发布文章"));
        assertFalse(sharedTag.contains("回收站主文章"));
        assertFalse(page("/archive").contains("回收站主文章"));
        assertFalse(page("/rss.xml").contains("回收站主文章"));
        assertFalse(page("/atom.xml").contains("回收站主文章"));
        assertFalse(page("/sitemap.xml").contains("/posts/" + p));
        expectStatus("/posts/" + p, 404);
        expectStatus("/files/" + p, 404);
        String qAfter = page("/posts/" + q);
        assertFalse(qAfter.contains("回收站主文章"), "neighbor/related must exclude trashed post");
        assertFalse(page("/admin/directories?dir=Java/回收", admin).contains("回收站主文章"));
        assertFalse(page("/admin?q=keywordalpha", admin).contains("回收站主文章"));

        // restore published post
        mockMvc.perform(post("/admin/trash/" + p + "/restore").cookie(admin))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/trash"))
                .andExpect(flash().attribute("msg", containsString("已恢复")));
        assertFalse(page("/admin/trash", admin).contains("回收站主文章"));
        assertTrue(page("/admin", admin).contains("回收站主文章"));
        String restored = page("/posts/" + p);
        assertTrue(restored.contains("回收站主文章"));
        assertTrue(restored.contains("回收站正文 keywordalpha"));
        assertTrue(page("/tags/回收标签").contains("回收站主文章"));
        assertTrue(page("/archive").contains("回收站主文章"));
        assertTrue(page("/rss.xml").contains("回收站主文章"));
        assertTrue(page("/sitemap.xml").contains("/posts/" + p));
        assertTrue(page("/posts/" + q).contains("回收站主文章"));

        // PDF isolation while published, then soft-delete hides PDF too
        assertTrue(page("/posts/" + pdf.id).contains("pdf-viewer"));
        mockMvc.perform(get("/files/" + pdf.id)).andExpect(status().isOk());
        softDelete(admin, pdf.id);
        assertTrue(Files.isRegularFile(pdf.file), "soft delete keeps pdf file");
        mockMvc.perform(get("/files/" + pdf.id)).andExpect(status().isNotFound());
        expectStatus("/posts/" + pdf.id, 404);
        assertFalse(page("/archive").contains("回收站PDF文章"));
        assertFalse(page("/rss.xml").contains("回收站PDF文章"));
        expectStatus("/files/" + pdf.id, 404, admin);
    }

    @Test
    void restoreKeepsDraftAndFutureScheduleWhileExpiredScheduleBecomesDraft() throws Exception {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        LocalDateTime future = LocalDateTime.of(2031, 1, 1, 10, 0);
        long draft = insertPost("回收站草稿", "## 草稿\n\n草稿内容", "摘要", "",
                true, now.minusHours(2), null, now.minusMinutes(5), null);
        long futureScheduled = insertPost("回收站未来定时", "## 未来\n\n内容", "摘要", "",
                true, future, future, now.minusMinutes(4), null);
        LocalDateTime expiredTime = now.minusHours(3);
        long expiredScheduled = insertPost("回收站过期定时", "## 过期\n\n内容", "摘要", "",
                true, expiredTime, expiredTime, now.minusMinutes(3), null);
        Cookie admin = loginAdmin();
        String trash = page("/admin/trash", admin);
        assertTrue(trash.contains("回收站草稿"));
        assertTrue(trash.contains("回收站未来定时"));
        assertTrue(trash.contains("回收站过期定时"));
        assertTrue(trash.contains("定时发布"));
        assertTrue(trash.contains("草稿"));

        // unknown or not-trashed operations return 404 and change nothing
        long normal = insertPost("正常文章", "## 正常\n\n内容", "摘要", "", false, now.minusHours(1));
        mockMvc.perform(post("/admin/trash/" + normal + "/restore").cookie(admin)).andExpect(status().isNotFound());
        mockMvc.perform(post("/admin/trash/" + normal + "/delete").cookie(admin)).andExpect(status().isNotFound());
        mockMvc.perform(post("/admin/trash/999999/restore").cookie(admin)).andExpect(status().isNotFound());

        mockMvc.perform(post("/admin/trash/" + draft + "/restore").cookie(admin))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("msg", containsString("已恢复")));
        expectStatus("/posts/" + draft, 404);
        String draftEdit = page("/admin/posts/" + draft + "/edit", admin);
        assertTrue(draftEdit.contains("value=\"DRAFT\" checked=\"checked\""));

        mockMvc.perform(post("/admin/trash/" + futureScheduled + "/restore").cookie(admin))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("msg", containsString("已恢复")));
        expectStatus("/posts/" + futureScheduled, 404);
        String scheduledEdit = page("/admin/posts/" + futureScheduled + "/edit", admin);
        assertTrue(scheduledEdit.contains("value=\"SCHEDULED\" checked=\"checked\""));
        assertTrue(scheduledEdit.contains("value=\"2031-01-01T10:00\""));
        assertEquals(200, mockMvc.perform(get("/admin/posts/" + futureScheduled + "/preview").cookie(admin))
                .andReturn().getResponse().getStatus());
        String adminList = page("/admin", admin);
        assertTrue(adminList.contains("回收站未来定时"));
        assertTrue(adminList.contains("定时发布"));

        MvcResult expiredRestore = mockMvc.perform(post("/admin/trash/" + expiredScheduled + "/restore").cookie(admin))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("msg", containsString("已恢复为草稿")))
                .andReturn();
        assertNotNull(expiredRestore.getFlashMap());
        expectStatus("/posts/" + expiredScheduled, 404);
        String expiredEdit = page("/admin/posts/" + expiredScheduled + "/edit", admin);
        assertTrue(expiredEdit.contains("value=\"DRAFT\" checked=\"checked\""));
        assertFalse(expiredEdit.contains("value=\"" + expiredTime.toString().replace(":00", "") + "\""));
        assertTrue(Pattern.compile("name=\"scheduledAt\"[^>]*value=\"\"").matcher(expiredEdit).find(),
                "expired schedule should be cleared after restore");
    }

    @Test
    void permanentDeleteAndEmptyTrashRemovePostsPdfFilesAndTagLinks() throws Exception {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        long keeper = insertPost("保留文章", "## 保留\n\n正文", "摘要", "", false, now.minusHours(2), "永久标签");
        PdfFixture firstPdf = insertPdf("单个删除PDF", "资料", false, now.minusHours(2), null, now.minusMinutes(10), "永久标签");
        PdfFixture secondPdf = insertPdf("清空PDF一", "资料", false, now.minusHours(3), null, now.minusMinutes(9));
        PdfFixture thirdPdf = insertPdf("清空PDF二", "资料", false, now.minusHours(4), null, now.minusMinutes(8));
        long trashedMarkdown = insertPost("清空Markdown", "## 清理\n\n正文", "摘要", "", false,
                now.minusHours(5), null, now.minusMinutes(7), null, "永久标签");
        Cookie admin = loginAdmin();
        assertTrue(Files.isRegularFile(firstPdf.file));
        assertTrue(Files.isRegularFile(secondPdf.file));
        assertTrue(Files.isRegularFile(thirdPdf.file));

        mockMvc.perform(post("/admin/trash/" + firstPdf.id + "/delete").cookie(admin))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("msg", containsString("已永久删除")));
        assertFalse(Files.exists(firstPdf.file), "permanent delete removes pdf file");
        assertFalse(page("/admin/trash", admin).contains("单个删除PDF"));
        expectStatus("/admin/posts/" + firstPdf.id + "/edit", 404, admin);

        MvcResult emptied = mockMvc.perform(post("/admin/trash/empty").cookie(admin))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("msg", containsString("3")))
                .andReturn();
        assertNotNull(emptied.getFlashMap());
        assertFalse(Files.exists(secondPdf.file));
        assertFalse(Files.exists(thirdPdf.file));
        String emptyTrash = page("/admin/trash", admin);
        assertFalse(emptyTrash.contains("清空PDF一"));
        assertFalse(emptyTrash.contains("清空Markdown"));
        assertTrue(emptyTrash.contains("回收站是空的"));
        expectStatus("/admin/posts/" + trashedMarkdown + "/edit", 404, admin);
        expectStatus("/posts/" + secondPdf.id, 404);
        assertTrue(page("/admin", admin).contains("保留文章"));
        // tag link to trashed posts was removed; keeper still has the tag, admin count should be 1
        String adminTags = page("/admin/tags", admin);
        Matcher matcher = Pattern.compile("value=\"永久标签\"[\\s\\S]*?<td>\\s*<a[^>]*>(\\d+)</a>").matcher(adminTags);
        assertTrue(matcher.find(), "tag count row should exist");
        assertEquals("1", matcher.group(1));
        assertTrue(page("/tags/永久标签").contains("保留文章"));
    }

    @Test
    void trashPagePaginatesTwelveNewestFirst() throws Exception {
        LocalDateTime base = LocalDateTime.now().withNano(0);
        for (int i = 0; i < 13; i++) {
            insertPost(String.format("回收分页%02d", i), "## 分页\n\n正文", "摘要", "", false,
                    base.minusDays(2), null, base.minusMinutes(i + 1), null);
        }
        Cookie admin = loginAdmin();
        String first = page("/admin/trash", admin);
        assertEquals(12, count(first, "class=\"row-actions\""));
        assertTrue(first.contains("回收分页00"));
        assertTrue(first.contains("回收分页11"));
        assertFalse(first.contains("回收分页12"));
        assertTrue(first.contains("/admin/trash?page=2"));
        String second = page("/admin/trash?page=2", admin);
        assertEquals(1, count(second, "class=\"row-actions\""));
        assertTrue(second.contains("回收分页12"));
        assertFalse(second.contains("回收分页00"));
    }

    @Test
    void directoryCountsExcludeTrashAndTrashedPathsSurviveRenameAndProtectDirectory() throws Exception {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        insertPost("目录保留文章", "## 目录\n\n正文", "摘要", "Old/Sub", false,
                now.minusHours(1), "共享计数");
        long trashed = insertPost("目录回收文章", "## 目录\n\n正文", "摘要", "Old/Sub", false,
                now.minusHours(2), null, now.minusMinutes(5), null, "共享计数");
        insertPost("根保留文章", "## 根\n\n正文", "摘要", "", false, now.minusHours(1));
        insertPost("根回收文章", "## 根\n\n正文", "摘要", "", false,
                now.minusHours(2), null, now.minusMinutes(4), null);
        long onlyTrash = insertPost("仅回收目录文章", "## 目录\n\n正文", "摘要", "TrashOnly", false,
                now.minusHours(2), null, now.minusMinutes(3), null);
        Cookie admin = loginAdmin();
        String dirs = page("/admin/directories", admin);
        assertFalse(dirs.contains("目录回收文章"));
        assertFalse(dirs.contains("仅回收目录文章"));
        assertFalse(dirs.contains("根回收文章"));
        assertTrue(dirs.contains("目录保留文章"));
        assertFalse(page("/admin/directories?dir=Old/Sub", admin).contains("目录回收文章"));
        assertFalse(page("/admin/directories?dir=", admin).contains("根回收文章"));
        Matcher dirCount = Pattern.compile("data-dir=\"Old/Sub\"[\\s\\S]*?<span class=\"count\">(\\d+)</span>").matcher(dirs);
        assertTrue(dirCount.find());
        assertEquals("1", dirCount.group(1));
        Matcher rootCount = Pattern.compile("未分类\\s*<span class=\"count\">(\\d+)</span>").matcher(dirs);
        assertTrue(rootCount.find());
        assertEquals("1", rootCount.group(1));
        String adminTags = page("/admin/tags", admin);
        Matcher tagCount = Pattern.compile("value=\"共享计数\"[\\s\\S]*?<td>\\s*<a[^>]*>(\\d+)</a>").matcher(adminTags);
        assertTrue(tagCount.find());
        assertEquals("1", tagCount.group(1));

        // rename directory updates trashed post path as well
        mockMvc.perform(post("/admin/directories/rename").cookie(admin)
                        .param("path", "Old/Sub").param("newPath", "New/Sub"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("msg", containsString("已重命名")));
        assertTrue(page("/admin/directories", admin).contains("New/Sub"));
        mockMvc.perform(post("/admin/trash/" + trashed + "/restore").cookie(admin))
                .andExpect(status().is3xxRedirection());
        String restoredEdit = page("/admin/posts/" + trashed + "/edit", admin);
        assertTrue(restoredEdit.contains("value=\"New/Sub\""));

        // a directory containing only trashed posts cannot be deleted
        mockMvc.perform(post("/admin/directories/delete").cookie(admin).param("path", "TrashOnly"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errors", org.hamcrest.Matchers.hasItem(containsString("无法删除"))));
        assertTrue(page("/admin/directories", admin).contains("data-dir=\"TrashOnly\""));
        // restore and confirm path still intact
        mockMvc.perform(post("/admin/trash/" + onlyTrash + "/restore").cookie(admin))
                .andExpect(status().is3xxRedirection());
        assertTrue(page("/admin/posts/" + onlyTrash + "/edit", admin).contains("value=\"TrashOnly\""));
    }

    @Test
    void giteeSyncSkipsTrashedSourcePathAndResumesAfterRestore() throws Exception {
        String oldMarkdown = "# Trashed Old\n\nUpdated content from sync";
        String newMarkdown = "# Fresh Note\n\nFresh sync body";
        GITEE_RESPONSES.put("/user", "{\"login\":\"tester\"}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/git/trees/master",
                "{\"tree\":[{\"path\":\"Java/Old.md\",\"type\":\"blob\"},"
                        + "{\"path\":\"Java/New.md\",\"type\":\"blob\"}]}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/contents/Java/New.md",
                "{\"encoding\":\"base64\",\"content\":\""
                        + Base64.getEncoder().encodeToString(newMarkdown.getBytes(StandardCharsets.UTF_8)) + "\"}");

        LocalDateTime now = LocalDateTime.now().withNano(0);
        long oldId = insertPost("回收站旧同步文章", "## 旧内容\n\n旧正文", "旧摘要", "Java", false,
                now.minusHours(2), (LocalDateTime) null, (LocalDateTime) null, "ddlwwc/kb/Java/Old.md");
        Cookie admin = loginAdmin();
        softDelete(admin, oldId);
        mockMvc.perform(post("/admin/sync/config").cookie(admin)
                        .param("repo", "ddlwwc/kb").param("branch", "master").param("path", "")
                        .param("clientId", "").param("clientSecret", ""))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/admin/gitee/token").cookie(admin).param("token", "stub-token"))
                .andExpect(status().is3xxRedirection());

        String first = runSyncToCompletion(admin);
        assertTrue(first.contains("\"failed\":0"), first);
        assertTrue(first.contains("\"created\":1"), "new path should be created: " + first);
        assertTrue(first.contains("\"updated\":0"), "trashed path must be skipped: " + first);
        assertTrue(first.contains("\"processed\":2"), first);
        assertTrue(first.contains("\"total\":2"), first);
        assertTrue(page("/admin/trash", admin).contains("回收站旧同步文章"));
        expectStatus("/posts/" + oldId, 404);
        assertFalse(page("/admin", admin).contains("Trashed Old"));
        String fresh = searchPage("Fresh sync body");
        assertTrue(fresh.contains("Fresh Note"));
        assertFalse(searchPage("Updated content from sync").contains("Trashed Old"));

        // restore then sync updates the article again
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/contents/Java/Old.md",
                "{\"encoding\":\"base64\",\"content\":\""
                        + Base64.getEncoder().encodeToString(oldMarkdown.getBytes(StandardCharsets.UTF_8)) + "\"}");
        mockMvc.perform(post("/admin/trash/" + oldId + "/restore").cookie(admin))
                .andExpect(status().is3xxRedirection());
        assertTrue(page("/posts/" + oldId).contains("旧内容"));
        String second = runSyncToCompletion(admin);
        assertTrue(second.contains("\"failed\":0"), second);
        assertTrue(second.contains("\"created\":0"), second);
        assertTrue(second.contains("\"updated\":2"), "restored path and fresh path should update: " + second);
        String restoredPage = page("/posts/" + oldId);
        assertTrue(restoredPage.contains("Trashed Old"));
        assertTrue(restoredPage.contains("Updated content from sync"));
        assertFalse(page("/admin/trash", admin).contains("回收站旧同步文章"));
    }

    @Test
    void deletedAtColumnMigrationIsIdempotent() {
        jdbc.execute("ALTER TABLE post DROP COLUMN deleted_at");
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
                + "WHERE table_schema = DATABASE() AND table_name = 'post' AND column_name = 'deleted_at'", Integer.class));
        deletedAtMigrator.run(null);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
                + "WHERE table_schema = DATABASE() AND table_name = 'post' AND column_name = 'deleted_at'", Integer.class));
        deletedAtMigrator.run(null);
        deletedAtMigrator.run(null);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
                + "WHERE table_schema = DATABASE() AND table_name = 'post' AND column_name = 'deleted_at'", Integer.class));
    }
}
