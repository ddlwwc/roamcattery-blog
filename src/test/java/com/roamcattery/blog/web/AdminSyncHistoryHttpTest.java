package com.roamcattery.blog.web;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.roamcattery.blog.config.JwtService;
import com.roamcattery.blog.config.TimeConfig;
import com.roamcattery.blog.post.GiteeAutoSyncScheduler;
import com.roamcattery.blog.render.MarkdownText;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@Import(AdminSyncHistoryHttpTest.ClockTestConfig.class)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:mysql://127.0.0.1:3306/roamcattery_blog_test?createDatabaseIfNotExist=true&useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false",
        "spring.datasource.username=root",
        "spring.datasource.password=123456",
        "spring.sql.init.mode=always",
        "blog.seed-demo=false",
        "blog.admin.password=admin123",
        "blog.page-size=12",
        "blog.upload-dir=target/test-uploads-sync",
        "blog.gitee.auto-sync-check-ms=40"
})
class AdminSyncHistoryHttpTest {

    private static final LocalDateTime TEST_NOW = LocalDateTime.of(2030, 1, 15, 12, 0);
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

    @TestConfiguration
    static class ClockTestConfig {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(TEST_NOW, TimeConfig.ZONE);
        }
    }

    static class MutableClock extends Clock {
        private final ZoneId zone;
        private volatile Instant instant;

        MutableClock(LocalDateTime localDateTime, ZoneId zone) {
            this.zone = zone;
            this.instant = localDateTime.atZone(zone).toInstant();
        }

        void set(LocalDateTime localDateTime) {
            this.instant = localDateTime.atZone(zone).toInstant();
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(Instant.ofEpochMilli(instant.toEpochMilli()), zone);
        }

        private MutableClock(Instant instant, ZoneId zone) {
            this.zone = zone;
            this.instant = instant;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ApplicationContext applicationContext;
    @Autowired
    private MutableClock clock;
    @Autowired
    private GiteeAutoSyncScheduler autoSyncScheduler;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void clean() {
        clock.set(TEST_NOW);
        jdbc.execute("DELETE FROM sync_task");
        jdbc.execute("DELETE FROM post_tag");
        jdbc.execute("DELETE FROM tag");
        jdbc.execute("DELETE FROM directory");
        jdbc.execute("DELETE FROM post");
        jdbc.execute("DELETE FROM site_setting WHERE k <> 'jwt.secret'");
        GITEE_RESPONSES.clear();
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

    private String rawPage(String path) throws Exception {
        return mockMvc.perform(get(path)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private JsonNode taskJson(String id, Cookie admin) throws Exception {
        return objectMapper.readTree(page("/admin/sync/tasks/" + id, admin));
    }

    private long insertPost(String title, String content, String sourcePath) {
        jdbc.update("INSERT INTO post (title, summary, content_md, content_text, kind, source_path, dir_path, draft, published_at) "
                        + "VALUES (?, '摘要', ?, ?, 'MARKDOWN', ?, 'Java', 0, ?)",
                title, content, MarkdownText.toPlainText(content), sourcePath, TEST_NOW.minusHours(1));
        return jdbc.queryForObject("SELECT MAX(id) FROM post WHERE title = ?", Long.class, title);
    }

    private void configureAndLoginGitee(Cookie admin) throws Exception {
        mockMvc.perform(post("/admin/sync/config").cookie(admin)
                        .param("repo", "ddlwwc/kb").param("branch", "master").param("path", "")
                        .param("clientId", "").param("clientSecret", ""))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/admin/gitee/token").cookie(admin).param("token", "stub-token"))
                .andExpect(status().is3xxRedirection());
    }

    private JsonNode runManualSync(Cookie admin) throws Exception {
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
                return objectMapper.readTree(statusJson);
            }
            Thread.sleep(100);
        }
        assertTrue(statusJson.contains("\"running\":false"), "sync did not finish: " + statusJson);
        return objectMapper.readTree(statusJson);
    }

    private void stubMediaContent(String path, String markdown) {
        GITEE_RESPONSES.put(path, "{\"encoding\":\"base64\",\"content\":\""
                + Base64.getEncoder().encodeToString(markdown.getBytes(StandardCharsets.UTF_8)) + "\"}");
    }

    private String waitForScheduledTasks(Cookie admin, int expected) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        String history = "";
        while (System.currentTimeMillis() < deadline) {
            history = page("/admin/sync/history", admin);
            if (count(history, ">定时<") >= expected && !history.contains("同步中")) {
                return history;
            }
            Thread.sleep(50);
        }
        assertTrue(count(history, ">定时<") >= expected, "expected " + expected + " scheduled tasks, got: " + history);
        return history;
    }

    private void insertSyncTaskRow(String id, String repo, String branch, String repoPath, String trigger,
                                   String status, int total, int processed, int created, int updated, int failed,
                                   String errors, boolean truncated, String message,
                                   LocalDateTime startedAt, LocalDateTime finishedAt) {
        jdbc.update("INSERT INTO sync_task (id, repo, branch, repo_path, trigger_type, status, total, processed, "
                        + "created_count, updated_count, failed_count, errors, errors_truncated, message, "
                        + "started_at, finished_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, repo, branch, repoPath, trigger, status, total, processed, created, updated, failed,
                errors, truncated ? 1 : 0, message, startedAt, finishedAt);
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
    void manualSyncPersistsHistoryAndHistoryPagesReadStoredTasks() throws Exception {
        GITEE_RESPONSES.put("/user", "{\"login\":\"tester\"}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/git/trees/master",
                "{\"tree\":[{\"path\":\"Java/Old.md\",\"type\":\"blob\"},"
                        + "{\"path\":\"Java/New.md\",\"type\":\"blob\"}]}");
        stubMediaContent("/repos/ddlwwc/kb/contents/Java/Old.md", "# Old From Sync\n\nUpdated old body");
        stubMediaContent("/repos/ddlwwc/kb/contents/Java/New.md", "# New From Sync\n\nBrand new body");
        insertPost("旧文章", "## 旧\n\n旧正文", "ddlwwc/kb/Java/Old.md");
        Cookie admin = loginAdmin();
        mockMvc.perform(get("/admin/sync/history"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login"));
        mockMvc.perform(get("/admin/sync/tasks/anything"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login"));
        configureAndLoginGitee(admin);

        JsonNode task = runManualSync(admin);
        String taskId = task.get("id").asText();
        assertFalse(task.get("running").asBoolean());
        assertEquals("SUCCESS", task.get("status").asText());
        assertEquals("已完成", task.get("statusLabel").asText());
        assertEquals("MANUAL", task.get("trigger").asText());
        assertEquals("手动", task.get("triggerLabel").asText());
        assertEquals("ddlwwc/kb", task.get("repo").asText());
        assertEquals("master", task.get("branch").asText());
        assertEquals(2, task.get("processed").asInt());
        assertEquals(2, task.get("total").asInt());
        assertEquals(1, task.get("created").asInt());
        assertEquals(1, task.get("updated").asInt());
        assertEquals(0, task.get("failed").asInt());
        assertEquals("2030-01-15 12:00:00", task.get("startedAtText").asText());
        assertEquals("2030-01-15 12:00:00", task.get("finishedAtText").asText());
        assertEquals("同步完成", task.get("message").asText());
        assertEquals(100, task.get("progressPercent").asInt());

        String history = page("/admin/sync/history", admin);
        assertTrue(history.contains("class=\"admin-sidebar\""));
        assertTrue(Pattern.compile("href=\"/admin/sync/history\"[^>]*aria-current=\"page\"").matcher(history).find());
        assertTrue(history.contains(taskId));
        assertTrue(history.contains("手动"));
        assertTrue(history.contains("已完成"));
        assertTrue(history.contains("ddlwwc/kb"));
        assertTrue(history.contains("master"));
        assertTrue(history.contains("2 / 2"));
        assertTrue(history.contains("1 / 1 / 0"));
        assertTrue(history.contains("同步完成"));
        assertTrue(history.contains("/admin/sync/monitor?task=" + taskId));
        assertEquals(1, count(history, "class=\"sync-history-row\""));
        String syncPage = page("/admin/sync", admin);
        assertTrue(syncPage.contains("/admin/sync/history"));
        assertTrue(Pattern.compile("href=\"/admin/sync\"[^>]*aria-current=\"page\"").matcher(syncPage).find());
        String monitor = page("/admin/sync/monitor?task=" + taskId, admin);
        assertTrue(monitor.contains("/admin/sync/history"));
        assertTrue(monitor.contains("ddlwwc/kb"));
        assertTrue(monitor.contains(taskId));
        assertTrue(Pattern.compile("href=\"/admin/sync\"[^>]*aria-current=\"page\"").matcher(monitor).find());

        // A stored historical task (simulating a task persisted before restart) is readable through the monitor JSON/view.
        LocalDateTime oldStart = TEST_NOW.minusMinutes(10);
        insertSyncTaskRow("hist0001", "ddlwwc/old", "dev", "posts", "SCHEDULED", "PARTIAL_FAILED",
                3, 3, 1, 1, 1, "Bad.md：404 Not Found", false, "同步完成，部分文件失败",
                oldStart, oldStart.plusSeconds(5));
        JsonNode persisted = taskJson("hist0001", admin);
        assertEquals("PARTIAL_FAILED", persisted.get("status").asText());
        assertEquals("部分失败", persisted.get("statusLabel").asText());
        assertEquals("SCHEDULED", persisted.get("trigger").asText());
        assertEquals("定时", persisted.get("triggerLabel").asText());
        assertEquals(1, persisted.get("failed").asInt());
        assertEquals("Bad.md：404 Not Found", persisted.get("errors").get(0).asText());
        assertFalse(persisted.get("running").asBoolean());
        assertFalse(persisted.get("errorsTruncated").asBoolean());
        String persistedMonitor = page("/admin/sync/monitor?task=hist0001", admin);
        assertTrue(persistedMonitor.contains("ddlwwc/old"));
        assertTrue(persistedMonitor.contains("部分失败"));
        assertTrue(persistedMonitor.contains("同步完成，部分文件失败"));
        assertTrue(persistedMonitor.contains("Bad.md：404 Not Found"));
        String historyTwo = page("/admin/sync/history", admin);
        assertTrue(historyTwo.contains("hist0001"));
        assertTrue(historyTwo.contains("定时"));
        assertTrue(historyTwo.contains("ddlwwc/old"));
        assertTrue(historyTwo.contains("Bad.md：404 Not Found"));
        assertEquals(2, count(historyTwo, "class=\"sync-history-row\""));
        assertTrue(historyTwo.indexOf(taskId) < historyTwo.indexOf("hist0001"), "newest task first");
    }

    @Test
    void partialAndFailedSyncsPersistErrorsAndMessages() throws Exception {
        GITEE_RESPONSES.put("/user", "{\"login\":\"tester\"}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/git/trees/master",
                "{\"tree\":[{\"path\":\"Java/Good.md\",\"type\":\"blob\"},"
                        + "{\"path\":\"Java/Bad.md\",\"type\":\"blob\"}]}");
        stubMediaContent("/repos/ddlwwc/kb/contents/Java/Good.md", "# Good Note\n\nGood body");
        Cookie admin = loginAdmin();
        configureAndLoginGitee(admin);

        JsonNode partial = runManualSync(admin);
        assertEquals("PARTIAL_FAILED", partial.get("status").asText());
        assertEquals("部分失败", partial.get("statusLabel").asText());
        assertEquals(1, partial.get("created").asInt());
        assertEquals(1, partial.get("failed").asInt());
        assertEquals(2, partial.get("processed").asInt());
        assertTrue(partial.get("errors").toString().contains("Bad.md"));
        String history = page("/admin/sync/history", admin);
        assertTrue(history.contains(partial.get("id").asText()));
        assertTrue(history.contains("部分失败"));
        assertTrue(history.contains("Bad.md"));
        assertTrue(history.contains("同步完成，部分文件失败"));
        assertTrue(history.contains("失败明细"));

        // invalid directory -> FAILED task with message persisted
        mockMvc.perform(post("/admin/sync/config").cookie(admin)
                        .param("repo", "ddlwwc/kb").param("branch", "master").param("path", "Missing")
                        .param("clientId", "").param("clientSecret", ""))
                .andExpect(status().is3xxRedirection());
        JsonNode failed = runManualSync(admin);
        assertEquals("FAILED", failed.get("status").asText());
        assertEquals("失败", failed.get("statusLabel").asText());
        assertEquals(0, failed.get("processed").asInt());
        assertTrue(failed.get("message").asText().contains("仓库中不存在目录"));
        String historyFailed = page("/admin/sync/history", admin);
        assertTrue(historyFailed.contains(failed.get("id").asText()));
        assertTrue(historyFailed.contains("失败"));
        assertTrue(historyFailed.contains("仓库中不存在目录"));
        assertEquals(2, count(historyFailed, "class=\"sync-history-row\""));
    }

    @Test
    void historyRetainsLatestFiftyTasks() throws Exception {
        LocalDateTime base = TEST_NOW.minusHours(3);
        for (int i = 0; i < 55; i++) {
            String id = String.format("hist%02d", i);
            LocalDateTime start = base.plusMinutes(i);
            insertSyncTaskRow(id, "ddlwwc/kb", "master", "", "MANUAL", "SUCCESS",
                    1, 1, 0, 1, 0, "", false, "同步完成", start, start.plusSeconds(2));
        }
        GITEE_RESPONSES.put("/user", "{\"login\":\"tester\"}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/git/trees/master",
                "{\"tree\":[{\"path\":\"Root/One.md\",\"type\":\"blob\"}]}");
        stubMediaContent("/repos/ddlwwc/kb/contents/Root/One.md", "# One\n\nBody");
        Cookie admin = loginAdmin();
        configureAndLoginGitee(admin);
        JsonNode fresh = runManualSync(admin);
        assertEquals("SUCCESS", fresh.get("status").asText());
        String history = page("/admin/sync/history", admin);
        assertEquals(50, count(history, "class=\"sync-history-row\""));
        assertTrue(history.contains(fresh.get("id").asText()));
        assertTrue(history.contains("hist54"));
        assertTrue(history.contains("hist06"));
        assertFalse(history.contains("hist05"));
        assertFalse(history.contains("hist00"));
        mockMvc.perform(get("/admin/sync/tasks/hist05").cookie(admin)).andExpect(status().isNotFound());
        mockMvc.perform(get("/admin/sync/tasks/hist54").cookie(admin)).andExpect(status().isOk());
        mockMvc.perform(get("/admin/sync/tasks/hist00").cookie(admin)).andExpect(status().isNotFound());
    }

    @Test
    void startupRecoveryMarksRunningTasksFailed() throws Exception {
        insertSyncTaskRow("stale001", "ddlwwc/kb", "master", "posts", "SCHEDULED", "RUNNING",
                0, 0, 0, 0, 0, "", false, "", TEST_NOW.minusMinutes(5), null);
        applicationContext.publishEvent(new ApplicationReadyEvent(
                new SpringApplication(), new String[0],
                (ConfigurableApplicationContext) applicationContext, Duration.ZERO));
        Cookie admin = loginAdmin();
        JsonNode recovered = taskJson("stale001", admin);
        assertEquals("FAILED", recovered.get("status").asText());
        assertEquals("失败", recovered.get("statusLabel").asText());
        assertFalse(recovered.get("running").asBoolean());
        assertEquals("服务重启导致任务中断", recovered.get("message").asText());
        assertEquals("2030-01-15 12:00:00", recovered.get("finishedAtText").asText());
        String history = page("/admin/sync/history", admin);
        assertTrue(history.contains("stale001"));
        assertTrue(history.contains("失败"));
        assertTrue(history.contains("服务重启导致任务中断"));
        String monitor = page("/admin/sync/monitor?task=stale001", admin);
        assertTrue(monitor.contains("服务重启导致任务中断"));
    }

    @Test
    void sameSecondTasksAreOrderedByNewestSequenceFirst() throws Exception {
        GITEE_RESPONSES.put("/user", "{\"login\":\"tester\"}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/git/trees/master",
                "{\"tree\":[{\"path\":\"Root/One.md\",\"type\":\"blob\"}]}");
        stubMediaContent("/repos/ddlwwc/kb/contents/Root/One.md", "# One\n\nBody");
        Cookie admin = loginAdmin();
        configureAndLoginGitee(admin);
        JsonNode first = runManualSync(admin);
        JsonNode second = runManualSync(admin);
        String firstId = first.get("id").asText();
        String secondId = second.get("id").asText();
        assertFalse(firstId.equals(secondId));
        assertEquals("2030-01-15 12:00:00", first.get("startedAtText").asText());
        assertEquals("2030-01-15 12:00:00", second.get("startedAtText").asText());
        String history = page("/admin/sync/history", admin);
        assertEquals(2, count(history, "class=\"sync-history-row\""));
        assertTrue(history.indexOf(secondId) < history.indexOf(firstId), "higher seq should be listed first");
    }

    @Test
    void autoSyncSettingsValidateResetBaselineAndTriggerDueTask() throws Exception {
        GITEE_RESPONSES.put("/user", "{\"login\":\"tester\"}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/git/trees/master",
                "{\"tree\":[{\"path\":\"Auto/Note.md\",\"type\":\"blob\"}]}");
        stubMediaContent("/repos/ddlwwc/kb/contents/Auto/Note.md", "# Auto Note\n\nAuto sync body");
        Cookie admin = loginAdmin();
        mockMvc.perform(post("/admin/sync/auto").param("interval", "HOURLY"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login"));
        String syncPage = page("/admin/sync", admin);
        assertTrue(syncPage.contains("自动同步"));
        assertTrue(syncPage.contains("当前设置：<strong>关闭</strong>"));
        for (String option : new String[]{"关闭", "每 1 小时", "每 6 小时", "每 24 小时"}) {
            assertTrue(syncPage.contains(option), option);
        }
        mockMvc.perform(post("/admin/sync/auto").cookie(admin).param("interval", "WEEKLY"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errors", org.hamcrest.Matchers.hasItem(containsString("无效"))));
        assertTrue(page("/admin/sync", admin).contains("当前设置：<strong>关闭</strong>"));

        configureAndLoginGitee(admin);
        clock.set(TEST_NOW.plusHours(2));
        Thread.sleep(200);
        assertTrue(giteeSyncServiceHistoryIsEmpty(admin), "OFF should not trigger auto sync");

        mockMvc.perform(post("/admin/sync/auto").cookie(admin).param("interval", "HOURLY"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("msg", containsString("每 1 小时")));
        String hourlyPage = page("/admin/sync", admin);
        assertTrue(hourlyPage.contains("当前设置：<strong>每 1 小时</strong>"));
        clock.set(TEST_NOW.plusHours(2).plusMinutes(30));
        Thread.sleep(200);
        assertTrue(giteeSyncServiceHistoryIsEmpty(admin), "not due before one hour");

        clock.set(TEST_NOW.plusHours(3).plusMinutes(1));
        String history = waitForScheduledTasks(admin, 1);
        assertTrue(history.contains("已完成"));
        assertTrue(history.contains("ddlwwc/kb"));
        Matcher idMatcher = Pattern.compile("href=\"/admin/sync/monitor\\?task=([0-9a-f]+)\"").matcher(history);
        assertTrue(idMatcher.find());
        JsonNode autoTask = taskJson(idMatcher.group(1), admin);
        assertEquals("SCHEDULED", autoTask.get("trigger").asText());
        assertEquals("定时", autoTask.get("triggerLabel").asText());
        assertEquals("SUCCESS", autoTask.get("status").asText());
        assertEquals(1, autoTask.get("created").asInt());
        assertTrue(page("/admin", admin).contains("Auto Note"));

        // Saving the interval resets the baseline: 70 minutes after first save but 40 after reset still waits.
        clock.set(TEST_NOW.plusHours(4));
        mockMvc.perform(post("/admin/sync/auto").cookie(admin).param("interval", "HOURLY"))
                .andExpect(status().is3xxRedirection());
        clock.set(TEST_NOW.plusHours(4).plusMinutes(30));
        mockMvc.perform(post("/admin/sync/auto").cookie(admin).param("interval", "HOURLY"))
                .andExpect(status().is3xxRedirection());
        clock.set(TEST_NOW.plusHours(5).plusMinutes(10));
        Thread.sleep(250);
        assertEquals(1, count(page("/admin/sync/history", admin), ">定时<"), "baseline reset should delay next run");
        clock.set(TEST_NOW.plusHours(5).plusMinutes(36));
        waitForScheduledTasks(admin, 2);
    }

    @Test
    void autoSyncSkipsWhileTaskIsRunning() throws Exception {
        GITEE_RESPONSES.put("/user", "{\"login\":\"tester\"}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/git/trees/master",
                "{\"tree\":[{\"path\":\"Auto/Note.md\",\"type\":\"blob\"}]}");
        stubMediaContent("/repos/ddlwwc/kb/contents/Auto/Note.md", "# Auto Note\n\nAuto sync body");
        Cookie admin = loginAdmin();
        configureAndLoginGitee(admin);
        clock.set(TEST_NOW);
        mockMvc.perform(post("/admin/sync/auto").cookie(admin).param("interval", "HOURLY"))
                .andExpect(status().is3xxRedirection());
        insertSyncTaskRow("runfix01", "ddlwwc/kb", "master", "", "MANUAL", "RUNNING",
                0, 0, 0, 0, 0, "", false, "", TEST_NOW, null);
        clock.set(TEST_NOW.plusHours(2));
        Thread.sleep(250);
        String history = page("/admin/sync/history", admin);
        assertEquals(1, count(history, "class=\"sync-history-row\""));
        assertEquals(0, count(history, ">定时<"), "must not start while another task is running");
        jdbc.update("UPDATE sync_task SET status = 'SUCCESS', finished_at = ? WHERE id = 'runfix01'",
                TEST_NOW.plusHours(2));
        waitForScheduledTasks(admin, 1);
        assertEquals(2, count(page("/admin/sync/history", admin), "class=\"sync-history-row\""));
    }

    @Test
    void autoSyncSkipsUnauthorizedAndUsesLatestScheduledStartAsStartupBaseline() throws Exception {
        GITEE_RESPONSES.put("/user", "{\"login\":\"tester\"}");
        GITEE_RESPONSES.put("/repos/ddlwwc/kb/git/trees/master",
                "{\"tree\":[{\"path\":\"Auto/Note.md\",\"type\":\"blob\"}]}");
        stubMediaContent("/repos/ddlwwc/kb/contents/Auto/Note.md", "# Auto Note\n\nAuto sync body");
        Cookie admin = loginAdmin();
        // interval enabled but no token configured -> silently skipped, no task created
        mockMvc.perform(post("/admin/sync/auto").cookie(admin).param("interval", "HOURLY"))
                .andExpect(status().is3xxRedirection());
        clock.set(TEST_NOW.plusHours(2));
        Thread.sleep(200);
        assertTrue(giteeSyncServiceHistoryIsEmpty(admin), "unauthorized auto sync must be skipped");

        clock.set(TEST_NOW);
        configureAndLoginGitee(admin);
        clock.set(TEST_NOW);
        mockMvc.perform(post("/admin/sync/auto").cookie(admin).param("interval", "HOURLY"))
                .andExpect(status().is3xxRedirection());
        insertSyncTaskRow("baseauto", "ddlwwc/kb", "master", "", "SCHEDULED", "SUCCESS",
                1, 1, 0, 1, 0, "", false, "同步完成",
                TEST_NOW.minusMinutes(30), TEST_NOW.minusMinutes(29));
        autoSyncScheduler.onReady();
        clock.set(TEST_NOW.plusMinutes(20));
        Thread.sleep(200);
        assertEquals(1, count(page("/admin/sync/history", admin), "class=\"sync-history-row\""));
        assertEquals(1, count(page("/admin/sync/history", admin), ">定时<"));
        clock.set(TEST_NOW.plusMinutes(36));
        waitForScheduledTasks(admin, 2);
        assertEquals(2, count(page("/admin/sync/history", admin), "class=\"sync-history-row\""));
    }

    private boolean giteeSyncServiceHistoryIsEmpty(Cookie admin) throws Exception {
        return !page("/admin/sync/history", admin).contains("class=\"sync-history-row\"");
    }
}
