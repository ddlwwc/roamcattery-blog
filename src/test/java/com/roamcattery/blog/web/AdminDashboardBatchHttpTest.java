package com.roamcattery.blog.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.roamcattery.blog.config.JwtService;
import com.roamcattery.blog.render.MarkdownText;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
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
        "blog.upload-dir=target/test-uploads-batch"
})
class AdminDashboardBatchHttpTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.execute("DELETE FROM sync_task");
        jdbc.execute("DELETE FROM post_tag");
        jdbc.execute("DELETE FROM tag");
        jdbc.execute("DELETE FROM directory");
        jdbc.execute("DELETE FROM post");
        jdbc.execute("DELETE FROM site_setting WHERE k <> 'jwt.secret'");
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

    private long insertPost(String title, String dirPath, boolean draft, LocalDateTime publishedAt,
                            LocalDateTime scheduledAt, LocalDateTime deletedAt, LocalDateTime updatedAt,
                            String... tags) {
        if (dirPath != null && !dirPath.isEmpty()) {
            String prefix = "";
            for (String segment : dirPath.split("/")) {
                prefix = prefix.isEmpty() ? segment : prefix + "/" + segment;
                jdbc.update("INSERT IGNORE INTO directory (path) VALUES (?)", prefix);
            }
        }
        String content = "## " + title + "\n\n正文";
        jdbc.update("INSERT INTO post (title, summary, content_md, content_text, kind, dir_path, draft, "
                        + "published_at, scheduled_at, deleted_at, created_at, updated_at) "
                        + "VALUES (?, '摘要', ?, ?, 'MARKDOWN', ?, ?, ?, ?, ?, ?, ?)",
                title, content, MarkdownText.toPlainText(content), dirPath == null ? "" : dirPath,
                draft ? 1 : 0, publishedAt, scheduledAt, deletedAt,
                updatedAt.minusHours(1), updatedAt);
        long id = jdbc.queryForObject("SELECT MAX(id) FROM post WHERE title = ?", Long.class, title);
        for (String tag : tags) {
            jdbc.update("INSERT IGNORE INTO tag (name) VALUES (?)", tag);
            Long tagId = jdbc.queryForObject("SELECT id FROM tag WHERE name = ?", Long.class, tag);
            jdbc.update("INSERT IGNORE INTO post_tag (post_id, tag_id) VALUES (?, ?)", id, tagId);
        }
        return id;
    }

    private void insertSyncTask(String id, LocalDateTime startedAt) {
        jdbc.update("INSERT INTO sync_task (id, repo, branch, repo_path, trigger_type, status, total, processed, "
                        + "created_count, updated_count, failed_count, errors, errors_truncated, message, "
                        + "started_at, finished_at) VALUES (?, 'ddlwwc/kb', 'master', '', 'MANUAL', 'SUCCESS', "
                        + "3, 3, 2, 1, 0, '', 0, '同步完成', ?, ?)",
                id, startedAt, startedAt.plusSeconds(3));
    }

    private static String stat(String html, String key) {
        Matcher matcher = Pattern.compile("data-stat=\"" + key + "\"[\\s\\S]*?<strong>(\\d+)</strong>").matcher(html);
        assertTrue(matcher.find(), "stat " + key);
        return matcher.group(1);
    }

    private static String statusCount(String html, String status) {
        Matcher matcher = Pattern.compile("data-status=\"" + status + "\"[^>]*data-count=\"(\\d+)\"").matcher(html);
        assertTrue(matcher.find(), "status count " + status);
        return matcher.group(1);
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

    @Test
    void dashboardShowsCountsRecentPostsLatestSyncAndQuickLinks() throws Exception {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        // non-deleted: 4 published, 1 draft, 1 scheduled (6 total); updated_at determines recent order
        insertPost("最新文章A", "Java/并发", false, now.minusDays(5), null, null, now.minusMinutes(10), "标签A");
        insertPost("文章B", "Java", false, now.minusDays(4), null, null, now.minusMinutes(20), "标签A", "标签B");
        insertPost("草稿C", "", true, now.minusDays(3), null, null, now.minusMinutes(30), "标签C");
        insertPost("定时D", "", true, LocalDateTime.of(2031, 1, 1, 10, 0),
                LocalDateTime.of(2031, 1, 1, 10, 0), null, now.minusMinutes(40));
        insertPost("文章E", "", false, now.minusDays(2), null, null, now.minusMinutes(50));
        insertPost("文章F", "", false, now.minusDays(1), null, null, now.minusMinutes(60));
        // trashed posts must be excluded from counts and recent updates
        insertPost("回收已发布G", "", false, now.minusDays(1), null, now, now.minusMinutes(1), "标签A");
        long draftH = insertPost("回收草稿H", "", true, now.minusDays(1), null, now, now.minusMinutes(2));
        insertSyncTask("dashsync", now.minusHours(2));

        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login"));
        MvcResult login = mockMvc.perform(post("/admin/login").param("password", "admin123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/dashboard"))
                .andReturn();
        String token = login.getResponse().getHeader("Set-Cookie").split(";", 2)[0]
                .substring((JwtService.COOKIE_NAME + "=").length());
        Cookie admin = new Cookie(JwtService.COOKIE_NAME, token);

        String dash = page("/admin/dashboard", admin);
        assertTrue(dash.contains("class=\"admin-shell\""));
        assertTrue(dash.contains("class=\"admin-sidebar\""));
        assertTrue(Pattern.compile("href=\"/admin/dashboard\"[^>]*aria-current=\"page\"").matcher(dash).find());
        assertTrue(dash.indexOf("href=\"/admin/dashboard\"") < dash.indexOf("href=\"/admin/posts/new\""),
                "概览 should be first sidebar item");
        assertFalse(dash.contains("class=\"site-header\""));
        assertEquals("4", stat(dash, "published"));
        assertEquals("1", stat(dash, "draft"));
        assertEquals("1", stat(dash, "scheduled"));
        assertEquals("3", stat(dash, "tags"));
        assertEquals("2", stat(dash, "directories"));

        assertTrue(dash.contains("最新文章A"));
        assertTrue(dash.contains("文章B"));
        assertTrue(dash.contains("草稿C"));
        assertTrue(dash.contains("定时D"));
        assertTrue(dash.contains("文章E"));
        assertFalse(dash.contains("文章F"), "sixth most recent non-deleted post should be omitted");
        assertFalse(dash.contains("回收已发布G"));
        assertFalse(dash.contains("回收草稿H"));
        assertTrue(dash.indexOf("最新文章A") < dash.indexOf("文章B"));
        assertTrue(dash.indexOf("文章B") < dash.indexOf("草稿C"));
        assertTrue(dash.indexOf("草稿C") < dash.indexOf("定时D"));
        assertTrue(dash.indexOf("定时D") < dash.indexOf("文章E"));
        assertTrue(dash.contains("/admin/posts/") && dash.contains("/preview"), "recent post links");

        assertTrue(dash.contains("ddlwwc/kb"));
        assertTrue(dash.contains("手动"));
        assertTrue(dash.contains("已完成"));
        assertTrue(dash.contains("同步完成"));
        assertTrue(dash.contains("/admin/sync/history"));
        assertTrue(dash.contains("/admin/sync/monitor?task=dashsync"));
        for (String quick : List.of("/admin/posts/new", "/admin/upload", "/admin/sync")) {
            assertTrue(dash.contains("href=\"" + quick + "\""), "quick link " + quick);
        }

        // /admin remains article management and highlights 文章管理
        String adminList = page("/admin", admin);
        assertTrue(adminList.contains("文章管理"));
        assertTrue(Pattern.compile("href=\"/admin\"[^>]*aria-current=\"page\"").matcher(adminList).find());
        assertTrue(adminList.contains("最新文章A"));
        assertFalse(adminList.contains("回收已发布G"));
        assertTrue(page("/admin?q=最新文章A", admin).contains("最新文章A"));
        assertFalse(page("/admin?q=最新文章A", admin).contains("文章B"));
        // trashed draft id not present in normal views
        assertFalse(page("/admin?q=回收草稿H", admin).contains("class=\"row-actions\""));

        jdbc.execute("DELETE FROM sync_task");
        String emptySync = page("/admin/dashboard", admin);
        assertTrue(emptySync.contains("暂无同步记录"));
    }

    @Test
    void articleStatusFilterAndBatchOperationsWorkWithSearchAndPagination() throws Exception {
        Cookie admin = loginAdmin();
        LocalDateTime now = LocalDateTime.now().withNano(0);
        long p1 = insertPost("已发布甲", "", false, LocalDateTime.of(2020, 1, 2, 3, 4), null, null, now.minusHours(1));
        long d1 = insertPost("草稿乙", "", true, LocalDateTime.of(2020, 2, 2, 3, 4), null, null, now.minusHours(2));
        long s1 = insertPost("定时丙", "", true, LocalDateTime.of(2031, 1, 1, 10, 0),
                LocalDateTime.of(2031, 1, 1, 10, 0), null, now.minusHours(3));
        long trashed = insertPost("回收丁", "", false, now.minusDays(2), null, now.minusMinutes(5), now.minusDays(1));
        assertTrue(p1 > 0 && d1 > 0 && s1 > 0 && trashed > 0);

        String all = page("/admin", admin);
        assertTrue(all.contains("已发布甲") && all.contains("草稿乙") && all.contains("定时丙"));
        assertFalse(all.contains("回收丁"));
        assertEquals("3", statusCount(all, "all"));
        assertEquals("1", statusCount(all, "published"));
        assertEquals("1", statusCount(all, "draft"));
        assertEquals("1", statusCount(all, "scheduled"));
        assertTrue(Pattern.compile("data-status=\"all\"[^>]*data-active=\"true\"").matcher(all).find());

        String published = page("/admin?status=published", admin);
        assertTrue(published.contains("已发布甲"));
        assertFalse(published.contains("草稿乙"));
        assertFalse(published.contains("定时丙"));
        assertFalse(published.contains("回收丁"));
        assertTrue(Pattern.compile("data-status=\"published\"[^>]*data-active=\"true\"").matcher(published).find());

        String draft = page("/admin?status=draft", admin);
        assertTrue(draft.contains("草稿乙"));
        assertFalse(draft.contains("已发布甲"));
        assertFalse(draft.contains("定时丙"));
        String scheduled = page("/admin?status=scheduled", admin);
        assertTrue(scheduled.contains("定时丙"));
        assertFalse(scheduled.contains("已发布甲"));
        assertFalse(scheduled.contains("草稿乙"));

        String fallback = page("/admin?status=bogus&q=甲", admin);
        assertTrue(fallback.contains("已发布甲"));
        assertFalse(fallback.contains("草稿乙"));
        assertTrue(Pattern.compile("data-status=\"all\"[^>]*data-active=\"true\"").matcher(fallback).find());

        // pagination + status + keyword combination
        for (int i = 0; i < 13; i++) {
            insertPost(String.format("筛选分页%02d", i), "", false,
                    LocalDateTime.of(2021, 1, 1, 10, 0).plusMinutes(i), null, null, now.minusHours(5).minusMinutes(i));
        }
        String page1 = page("/admin?status=published&q=筛选分页", admin);
        assertEquals(12, count(page1, "class=\"row-actions\""));
        assertTrue(page1.contains("筛选分页12"));
        assertFalse(page1.contains("筛选分页00"));
        assertTrue(page1.contains("page=2"));
        assertTrue(page1.contains("status=published"));
        assertTrue(Pattern.compile("href=\"/admin\\?page=2[^\"]*status=published\"").matcher(page1).find(),
                "pagination should preserve status and keyword");
        String page2 = page("/admin?status=published&q=筛选分页&page=2", admin);
        assertEquals(1, count(page2, "class=\"row-actions\""));
        assertTrue(page2.contains("筛选分页00"));

        // empty selection and invalid actions produce flash errors without side effects
        mockMvc.perform(post("/admin/posts/batch").cookie(admin)
                        .param("action", "publish").param("redirect", "/admin?status=draft"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin?status=draft"))
                .andExpect(flash().attribute("errors", hasItem(containsString("请先选择"))));
        mockMvc.perform(post("/admin/posts/batch").cookie(admin)
                        .param("action", "explode").param("postIds", String.valueOf(d1)))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errors", hasItem(containsString("无效"))));
        assertTrue(page("/admin?status=draft", admin).contains("草稿乙"));
        mockMvc.perform(post("/admin/posts/batch").cookie(admin)
                        .param("action", "publish").param("postIds", "999998", "999999"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errors", hasItem(containsString("没有可操作的文章"))));
        assertTrue(page("/admin?status=draft", admin).contains("草稿乙"));

        // batch publish: draft keeps past publishedAt; scheduled future resets publishedAt; trashed ignored
        mockMvc.perform(post("/admin/posts/batch").cookie(admin)
                        .param("action", "publish")
                        .param("postIds", String.valueOf(d1), String.valueOf(s1),
                                String.valueOf(trashed), "999999")
                        .param("redirect", "/admin?status=draft"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin?status=draft"))
                .andExpect(flash().attribute("msg", containsString("已发布 2")))
                .andExpect(flash().attribute("msg", containsString("忽略 2")));
        String d1Edit = page("/admin/posts/" + d1 + "/edit", admin);
        assertTrue(d1Edit.contains("value=\"PUBLISH\" checked=\"checked\""));
        assertTrue(d1Edit.contains("value=\"2020-02-02T03:04\""));
        String s1Edit = page("/admin/posts/" + s1 + "/edit", admin);
        assertTrue(s1Edit.contains("value=\"PUBLISH\" checked=\"checked\""));
        assertFalse(s1Edit.contains("value=\"2031-01-01T10:00\""));
        assertTrue(Pattern.compile("name=\"scheduledAt\"[^>]*value=\"\"").matcher(s1Edit).find());
        assertTrue(page("/posts/" + d1).contains("草稿乙"));
        assertTrue(page("/posts/" + s1).contains("定时丙"));
        assertTrue(page("/admin/trash", admin).contains("回收丁"));
        assertFalse(page("/admin", admin).contains("回收丁"));

        // batch draft: published -> draft, schedule cleared, publishedAt preserved
        long d2 = insertPost("批转草稿", "", false, LocalDateTime.of(2020, 3, 3, 3, 3), null, null, now.minusHours(4));
        mockMvc.perform(post("/admin/posts/batch").cookie(admin)
                        .param("action", "draft").param("postIds", String.valueOf(d2)))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("msg", containsString("转为草稿 1")));
        MvcResult notFound = mockMvc.perform(get("/posts/" + d2)).andReturn();
        assertEquals(404, notFound.getResponse().getStatus());
        String d2Edit = page("/admin/posts/" + d2 + "/edit", admin);
        assertTrue(d2Edit.contains("value=\"DRAFT\" checked=\"checked\""));
        assertTrue(d2Edit.contains("value=\"2020-03-03T03:03\""));
        assertTrue(page("/admin?status=draft", admin).contains("批转草稿"));

        // batch delete: moves to recycle bin, ignores already-trashed and missing ids
        long d3 = insertPost("批删除文章", "", false, now.minusDays(1), null, null, now.minusHours(5));
        mockMvc.perform(post("/admin/posts/batch").cookie(admin)
                        .param("action", "delete")
                        .param("postIds", String.valueOf(d3), String.valueOf(trashed), "999999"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("msg", containsString("移入回收站 1")))
                .andExpect(flash().attribute("msg", containsString("忽略 2")));
        assertFalse(page("/admin", admin).contains("批删除文章"));
        assertTrue(page("/admin/trash", admin).contains("批删除文章"));
        assertEquals(404, mockMvc.perform(get("/posts/" + d3)).andReturn().getResponse().getStatus());

        // existing batch tag endpoint still works
        mockMvc.perform(post("/admin/posts/tags/batch").cookie(admin)
                        .param("operation", "add").param("tagNames", "回归标签")
                        .param("postIds", String.valueOf(p1)).param("redirect", "/admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin"));
        assertTrue(page("/tags/回归标签").contains("已发布甲"));
    }
}
