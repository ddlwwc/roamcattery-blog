package com.roamcattery.blog.web;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.roamcattery.blog.config.JwtService;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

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
        "blog.upload-dir=target/test-uploads",
        "blog.site-url=http://localhost:8080"
})
class OptimizationHttpTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("DELETE FROM post_tag");
        jdbc.execute("DELETE FROM tag");
        jdbc.execute("DELETE FROM directory");
        jdbc.execute("DELETE FROM post");
        jdbc.execute("DELETE FROM site_setting WHERE k <> 'jwt.secret'");
    }

    private void insertPost(String title) {
        jdbc.update("INSERT INTO post (title, summary, content_md, content_text, kind, dir_path, draft, published_at) "
                        + "VALUES (?, '摘要', '# 正文', '正文', 'MARKDOWN', '', 0, NOW())",
                title);
    }

    private Cookie loginAdmin() throws Exception {
        MvcResult result = mockMvc.perform(post("/admin/login").param("password", "admin123"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String header = result.getResponse().getHeader("Set-Cookie");
        String token = header.split(";", 2)[0].substring((JwtService.COOKIE_NAME + "=").length());
        return new Cookie(JwtService.COOKIE_NAME, token);
    }

    @Test
    void securityHeadersAreSentOnPublicAndAdminPages() throws Exception {
        for (String path : List.of("/", "/admin/login", "/rss.xml", "/sitemap.xml", "/robots.txt")) {
            mockMvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("X-Frame-Options", "SAMEORIGIN"))
                    .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                    .andExpect(header().string("Permissions-Policy", containsString("camera=()")))
                    .andExpect(header().string("Content-Security-Policy",
                            containsString("default-src 'self'")))
                    .andExpect(header().string("Content-Security-Policy",
                            containsString("frame-ancestors 'self'")));
        }
        for (String path : List.of("/admin/login", "/admin/dashboard")) {
            mockMvc.perform(get(path))
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"));
        }
    }

    @Test
    void feedsAndSitemapReturnEtagAndSupportConditionalRequests() throws Exception {
        insertPost("第一篇");
        for (String path : List.of("/rss.xml", "/atom.xml", "/sitemap.xml")) {
            MvcResult first = mockMvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", containsString("max-age=300")))
                    .andReturn();
            String etag = first.getResponse().getHeader("ETag");
            assertNotNull(etag, "missing ETag for " + path);
            assertTrue(etag.startsWith("W/\"") && etag.endsWith("\""), "ETag should be weak and quoted: " + etag);

            mockMvc.perform(get(path).header("If-None-Match", etag))
                    .andExpect(status().isNotModified())
                    .andExpect(result -> assertEquals(0, result.getResponse().getContentLength()));

            insertPost("新增文章 " + path);
            MvcResult changed = mockMvc.perform(get(path).header("If-None-Match", etag))
                    .andExpect(status().isOk())
                    .andReturn();
            String newEtag = changed.getResponse().getHeader("ETag");
            assertNotNull(newEtag);
            assertNotEquals(etag, newEtag, "ETag should change after publishing a new post: " + path);
            jdbc.execute("DELETE FROM post");
            insertPost("第一篇");
        }
    }

    @Test
    void sitemapEtagChangesWhenTitleEditedWithinSameSecond() throws Exception {
        insertPost("原标题");
        Long id = jdbc.queryForObject("SELECT id FROM post WHERE title = '原标题'", Long.class);
        String etag = mockMvc.perform(get("/sitemap.xml"))
                .andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
        jdbc.update("UPDATE post SET title = '同秒改标题', updated_at = updated_at WHERE id = ?", id);
        MvcResult edited = mockMvc.perform(get("/sitemap.xml").header("If-None-Match", etag))
                .andExpect(status().isOk()).andReturn();
        assertNotEquals(etag, edited.getResponse().getHeader("ETag"));
        assertTrue(edited.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("/posts/" + id));
    }

    @Test
    void sitemapEtagChangesWhenPublishedTagRenamed() throws Exception {
        insertPost("标签ETag文章");
        Long postId = jdbc.queryForObject("SELECT id FROM post WHERE title = '标签ETag文章'", Long.class);
        jdbc.update("INSERT INTO tag (name) VALUES ('旧标签')");
        Long tagId = jdbc.queryForObject("SELECT id FROM tag WHERE name = '旧标签'", Long.class);
        jdbc.update("INSERT INTO post_tag (post_id, tag_id) VALUES (?, ?)", postId, tagId);
        String etag = mockMvc.perform(get("/sitemap.xml"))
                .andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
        jdbc.update("UPDATE tag SET name = '新标签' WHERE id = ?", tagId);
        MvcResult renamed = mockMvc.perform(get("/sitemap.xml").header("If-None-Match", etag))
                .andExpect(status().isOk()).andReturn();
        assertNotEquals(etag, renamed.getResponse().getHeader("ETag"));
        assertTrue(renamed.getResponse().getContentAsString(StandardCharsets.UTF_8)
                .contains("/tags/%E6%96%B0%E6%A0%87%E7%AD%BE"));
    }

    @Test
    void loginThrottleBlocksRepeatedFailuresButAllowsOtherClients() throws Exception {
        String blockedIp = "203.0.113.50";
        for (int i = 0; i < 8; i++) {
            mockMvc.perform(post("/admin/login").param("password", "wrong-" + i)
                            .with(request -> {
                                request.setRemoteAddr(blockedIp);
                                return request;
                            }))
                    .andExpect(status().isOk())
                    .andExpect(result -> assertTrue(
                            result.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("口令不正确")));
        }
        mockMvc.perform(post("/admin/login").param("password", "admin123")
                        .with(request -> {
                            request.setRemoteAddr(blockedIp);
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(result -> assertTrue(
                        result.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("尝试次数过多")));

        mockMvc.perform(post("/admin/login").param("password", "admin123")
                        .with(request -> {
                            request.setRemoteAddr("203.0.113.51");
                            return request;
                        }))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/admin/dashboard")));
    }

    @Test
    void loginThrottleUsesRealIpBehindTrustedProxy() throws Exception {
        for (int i = 0; i < 8; i++) {
            mockMvc.perform(post("/admin/login").param("password", "wrong-" + i)
                            .header("X-Real-IP", "198.51.100.7")
                            .with(request -> {
                                request.setRemoteAddr("172.17.0.1");
                                return request;
                            }))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(post("/admin/login").param("password", "admin123")
                        .header("X-Real-IP", "198.51.100.7")
                        .with(request -> {
                            request.setRemoteAddr("172.17.0.1");
                            return request;
                        }))
                .andExpect(status().isOk())
                .andExpect(result -> assertTrue(
                        result.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("尝试次数过多")));
        mockMvc.perform(post("/admin/login").param("password", "admin123")
                        .header("X-Real-IP", "198.51.100.8")
                        .with(request -> {
                            request.setRemoteAddr("172.17.0.1");
                            return request;
                        }))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void adminPostSaveRejectsOverlongTitleAndSummary() throws Exception {
        Cookie admin = loginAdmin();
        String longTitle = "标".repeat(256);
        MvcResult titleResult = mockMvc.perform(post("/admin/posts/save").cookie(admin)
                        .param("title", longTitle)
                        .param("summary", "摘要")
                        .param("contentMd", "# 正文")
                        .param("publishedAt", "2026-12-30T10:00")
                        .param("tagNames", "")
                        .param("dirPath", "")
                        .param("publishMode", "PUBLISH"))
                .andExpect(status().isOk()).andReturn();
        assertTrue(titleResult.getResponse().getContentAsString(StandardCharsets.UTF_8)
                .contains("标题不能超过 255 个字符"));

        String longSummary = "摘".repeat(501);
        MvcResult summaryResult = mockMvc.perform(post("/admin/posts/save").cookie(admin)
                        .param("title", "正常标题")
                        .param("summary", longSummary)
                        .param("contentMd", "# 正文")
                        .param("publishedAt", "2026-12-30T10:00")
                        .param("tagNames", "")
                        .param("dirPath", "")
                        .param("publishMode", "PUBLISH"))
                .andExpect(status().isOk()).andReturn();
        assertTrue(summaryResult.getResponse().getContentAsString(StandardCharsets.UTF_8)
                .contains("摘要不能超过 500 个字符"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM post", Integer.class));
    }

    @Test
    void postPageRendersLazyImagesAndAdminPagesHaveSingleFooter() throws Exception {
        Cookie admin = loginAdmin();
        mockMvc.perform(post("/admin/posts/save").cookie(admin)
                        .param("title", "图片懒加载文章")
                        .param("summary", "摘要")
                        .param("contentMd", "## 图片\n\n![示意图](https://example.com/pic.png)")
                        .param("publishedAt", "2026-12-30T10:00")
                        .param("tagNames", "")
                        .param("dirPath", "")
                        .param("publishMode", "PUBLISH"))
                .andExpect(status().is3xxRedirection());
        Long id = jdbc.queryForObject("SELECT id FROM post WHERE title = '图片懒加载文章'", Long.class);
        String postPage = mockMvc.perform(get("/posts/" + id))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(postPage.contains("loading=\"lazy\""));
        assertTrue(postPage.contains("decoding=\"async\""));
        assertTrue(postPage.contains("src=\"https://example.com/pic.png\""));

        for (String adminPath : List.of("/admin/directories", "/admin", "/admin/dashboard", "/admin/trash",
                "/admin/media", "/admin/sync/history")) {
            String page = mockMvc.perform(get(adminPath).cookie(admin))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertTrue(page.contains("<footer"), adminPath);
            assertFalse(page.contains("</footer>\n<footer"), adminPath + " should have a single footer");
            assertEquals(1, page.split("<footer", -1).length - 1, adminPath + " footer count");
        }
    }

    @Test
    void homePageHasDefaultMetaDescriptionAndRequiredIndexesExist() throws Exception {
        insertPost("首页文章");
        String home = mockMvc.perform(get("/"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(home.contains("<meta name=\"description\" content=\"Roamcattery 的个人博客，记录技术、生活与猫的一些笔记。\">"));

        List<String> indexes = jdbc.queryForList(
                "SELECT DISTINCT index_name FROM information_schema.statistics "
                        + "WHERE table_schema = DATABASE() AND table_name = 'post' "
                        + "AND index_name IN ('idx_post_public_list','idx_post_admin_list','idx_post_due','idx_post_dir')",
                String.class);
        assertEquals(4, indexes.size(), "expected all list/scheduler indexes: " + indexes);
    }

    @Test
    void sharedPagesDoNotLeakAdminMobileBarFromAdminSidebarFragment() throws Exception {
        insertPost("共享头部文章");
        for (String path : List.of("/", "/tags", "/archive", "/search?q=共享", "/posts/1")) {
            MvcResult result = mockMvc.perform(get(path)).andReturn();
            String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertFalse(html.contains("admin-mobilebar"), path + " should not include admin mobile bar");
        }
        for (String path : List.of("/tags", "/archive")) {
            String html = mockMvc.perform(get(path))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertTrue(html.contains("class=\"site-header\""), path + " should include site header");
        }
        Cookie admin = loginAdmin();
        String adminPage = mockMvc.perform(get("/admin").cookie(admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(adminPage.contains("admin-mobilebar"), "admin pages still need the mobile menu bar");
        assertFalse(adminPage.contains("class=\"site-header\""), "admin pages should not include public site header");
    }

    @Test
    void draftPreviewCarriesPreviewMarkerAndStaysAdminOnly() throws Exception {
        Cookie admin = loginAdmin();
        mockMvc.perform(post("/admin/posts/save").cookie(admin)
                        .param("title", "预览标记草稿")
                        .param("summary", "摘要")
                        .param("contentMd", "## 草稿内容\n\n正文")
                        .param("publishedAt", "2026-12-30T10:00")
                        .param("tagNames", "")
                        .param("dirPath", "")
                        .param("publishMode", "DRAFT"))
                .andExpect(status().is3xxRedirection());
        Long id = jdbc.queryForObject("SELECT id FROM post WHERE title = '预览标记草稿'", Long.class);
        mockMvc.perform(get("/posts/" + id)).andExpect(status().isNotFound());
        mockMvc.perform(get("/admin/posts/" + id + "/preview")).andExpect(status().is3xxRedirection());
        String preview = mockMvc.perform(get("/admin/posts/" + id + "/preview").cookie(admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(preview.contains("<meta name=\"preview-mode\" content=\"true\">"));
        assertTrue(preview.contains("content=\"noindex,nofollow\""));
        assertTrue(preview.contains("草稿内容"));
    }

    @Test
    void editingPostRefreshesUpdatedAtForFeedVersioning() throws Exception {
        Cookie admin = loginAdmin();
        mockMvc.perform(post("/admin/posts/save").cookie(admin)
                        .param("title", "初始标题")
                        .param("summary", "摘要")
                        .param("contentMd", "# 初始正文")
                        .param("publishedAt", "2026-12-30T10:00")
                        .param("tagNames", "")
                        .param("dirPath", "")
                        .param("publishMode", "PUBLISH"))
                .andExpect(status().is3xxRedirection());
        Long id = jdbc.queryForObject("SELECT id FROM post WHERE title = '初始标题'", Long.class);
        jdbc.update("UPDATE post SET updated_at = '2020-01-01 00:00:00' WHERE id = ?", id);
        LocalDateTime old = jdbc.queryForObject("SELECT updated_at FROM post WHERE id = ?", LocalDateTime.class, id);
        mockMvc.perform(post("/admin/posts/save").cookie(admin)
                        .param("id", String.valueOf(id))
                        .param("title", "更新后的标题")
                        .param("summary", "摘要")
                        .param("contentMd", "# 更新后的正文")
                        .param("publishedAt", "2026-12-30T10:00")
                        .param("tagNames", "")
                        .param("dirPath", "")
                        .param("publishMode", "PUBLISH"))
                .andExpect(status().is3xxRedirection());
        LocalDateTime updated = jdbc.queryForObject("SELECT updated_at FROM post WHERE id = ?", LocalDateTime.class, id);
        assertTrue(updated.isAfter(old), "editing post should refresh updated_at: " + updated);
    }

    @Test
    void savingPostPersistsWordCountForListPages() throws Exception {
        Cookie admin = loginAdmin();
        String content = "字".repeat(1000);
        mockMvc.perform(post("/admin/posts/save").cookie(admin)
                        .param("title", "字数统计文章")
                        .param("summary", "摘要")
                        .param("contentMd", content)
                        .param("publishedAt", "2026-12-30T10:00")
                        .param("tagNames", "")
                        .param("dirPath", "")
                        .param("publishMode", "PUBLISH"))
                .andExpect(status().is3xxRedirection());
        Long id = jdbc.queryForObject("SELECT id FROM post WHERE title = '字数统计文章'", Long.class);
        Integer wordCount = jdbc.queryForObject("SELECT word_count FROM post WHERE id = ?", Integer.class, id);
        assertEquals(1000, wordCount);
        mockMvc.perform(post("/admin/themes").cookie(admin).param("theme", "minimal"))
                .andExpect(status().is3xxRedirection());
        String home = mockMvc.perform(get("/"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(home.contains("字数统计文章"));
        assertTrue(home.contains("4 MIN READ"), "list page should read persisted word_count for reading minutes");
    }
}
