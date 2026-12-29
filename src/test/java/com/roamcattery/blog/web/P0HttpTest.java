package com.roamcattery.blog.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.roamcattery.blog.config.JwtService;
import com.roamcattery.blog.config.TimeConfig;
import com.roamcattery.blog.post.ScheduledAtMigrator;
import com.roamcattery.blog.post.ScheduledPublishingService;
import com.roamcattery.blog.render.MarkdownText;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

@SpringBootTest
@AutoConfigureMockMvc
@Import(P0HttpTest.ClockTestConfig.class)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:mysql://127.0.0.1:3306/roamcattery_blog_test?createDatabaseIfNotExist=true&useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false",
        "spring.datasource.username=root",
        "spring.datasource.password=123456",
        "spring.sql.init.mode=always",
        "blog.seed-demo=false",
        "blog.admin.password=admin123",
        "blog.page-size=12",
        "blog.upload-dir=target/test-uploads-p0",
        "blog.site-url=https://blog.example.test",
        "blog.publish.poll-interval-ms=40",
        "blog.publish.initial-delay-ms=40"
})
class P0HttpTest {

    private static final List<String> THEMES = List.of(
            "classic", "sidebar-left", "sidebar-right", "gallery", "magazine",
            "timeline", "terminal", "midnight", "newspaper", "minimal");
    private static final String BASE = "https://blog.example.test";
    private static final LocalDateTime TEST_NOW = LocalDateTime.of(2030, 1, 15, 12, 0);
    private static final byte[] SAMPLE_PDF = "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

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
            MutableClock cloned = new MutableClock(instant, zone);
            return cloned;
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
    private MutableClock clock;
    @Autowired
    private ScheduledAtMigrator scheduledAtMigrator;
    @Autowired
    private ScheduledPublishingService scheduledPublishingService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void reset() throws Exception {
        clock.set(TEST_NOW);
        jdbc.execute("DELETE FROM sync_task");
        jdbc.execute("DELETE FROM post_tag");
        jdbc.execute("DELETE FROM tag");
        jdbc.execute("DELETE FROM directory");
        jdbc.execute("DELETE FROM post");
        jdbc.execute("DELETE FROM site_setting WHERE k <> 'jwt.secret'");
        Path dir = Path.of("target/test-uploads-p0");
        Files.createDirectories(dir);
        Files.write(dir.resolve("sample.pdf"), SAMPLE_PDF);
    }

    private Cookie loginAdmin() throws Exception {
        MvcResult result = mockMvc.perform(post("/admin/login").param("password", "admin123"))
                .andExpect(status().is3xxRedirection()).andReturn();
        String header = result.getResponse().getHeader("Set-Cookie");
        String token = header.split(";", 2)[0].substring((JwtService.COOKIE_NAME + "=").length());
        return new Cookie(JwtService.COOKIE_NAME, token);
    }

    private MvcResult getResult(String path, Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder request = get(path);
        for (Cookie cookie : cookies) {
            request.cookie(cookie);
        }
        return mockMvc.perform(request).andReturn();
    }

    private String page(String path, Cookie... cookies) throws Exception {
        MvcResult result = getResult(path, cookies);
        assertEquals(200, result.getResponse().getStatus(), "GET " + path);
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String rawPage(String path) throws Exception {
        return mockMvc.perform(get(path)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private void setTheme(Cookie admin, String theme) throws Exception {
        mockMvc.perform(post("/admin/themes").cookie(admin).param("theme", theme))
                .andExpect(status().is3xxRedirection());
    }

    private long insertPost(String title, String contentMd, String summary, String dirPath,
                            boolean draft, LocalDateTime publishedAt, LocalDateTime scheduledAt) {
        String plain = MarkdownText.toPlainText(contentMd);
        jdbc.update("INSERT INTO post (title, summary, content_md, content_text, kind, dir_path, draft, published_at, scheduled_at) "
                        + "VALUES (?, ?, ?, ?, 'MARKDOWN', ?, ?, ?, ?)",
                title, summary, contentMd, plain, dirPath == null ? "" : dirPath,
                draft ? 1 : 0, publishedAt, scheduledAt);
        return jdbc.queryForObject("SELECT MAX(id) FROM post WHERE title = ?", Long.class, title);
    }

    private long insertRawPost(String title, String contentMd, String contentText, String summary,
                               String dirPath, boolean draft, LocalDateTime publishedAt, LocalDateTime scheduledAt) {
        jdbc.update("INSERT INTO post (title, summary, content_md, content_text, kind, dir_path, draft, published_at, scheduled_at) "
                        + "VALUES (?, ?, ?, ?, 'MARKDOWN', ?, ?, ?, ?)",
                title, summary, contentMd, contentText, dirPath == null ? "" : dirPath,
                draft ? 1 : 0, publishedAt, scheduledAt);
        return jdbc.queryForObject("SELECT MAX(id) FROM post WHERE title = ?", Long.class, title);
    }

    private long insertPdf(String title, String summary, String dirPath, boolean draft,
                           LocalDateTime publishedAt, LocalDateTime scheduledAt) {
        jdbc.update("INSERT INTO post (title, summary, content_md, content_text, kind, file_path, dir_path, draft, published_at, scheduled_at) "
                        + "VALUES (?, ?, '', '', 'PDF', 'sample.pdf', ?, ?, ?, ?)",
                title, summary, dirPath == null ? "" : dirPath, draft ? 1 : 0, publishedAt, scheduledAt);
        return jdbc.queryForObject("SELECT MAX(id) FROM post WHERE title = ?", Long.class, title);
    }

    private void tagPost(long postId, String... tagNames) {
        for (String name : tagNames) {
            jdbc.update("INSERT IGNORE INTO tag (name) VALUES (?)", name);
            Long tagId = jdbc.queryForObject("SELECT id FROM tag WHERE name = ?", Long.class, name);
            jdbc.update("INSERT IGNORE INTO post_tag (post_id, tag_id) VALUES (?, ?)", postId, tagId);
        }
    }

    private MvcResult saveRaw(Cookie admin, Long id, String title, String content, String summary,
                              String tagNames, String dirPath, String publishedAt,
                              String publishMode, String scheduledAt) throws Exception {
        MockHttpServletRequestBuilder request = post("/admin/posts/save").cookie(admin)
                .param("title", title)
                .param("summary", summary == null ? "" : summary)
                .param("contentMd", content)
                .param("tagNames", tagNames == null ? "" : tagNames)
                .param("dirPath", dirPath == null ? "" : dirPath)
                .param("publishedAt", publishedAt == null ? "2030-01-15T12:00" : publishedAt);
        if (id != null) {
            request.param("id", String.valueOf(id));
        }
        if (publishMode != null) {
            request.param("publishMode", publishMode);
        }
        if (scheduledAt != null) {
            request.param("scheduledAt", scheduledAt);
        }
        return mockMvc.perform(request).andReturn();
    }

    private void saveRedirect(Cookie admin, Long id, String title, String content, String summary,
                              String tagNames, String dirPath, String publishedAt,
                              String publishMode, String scheduledAt) throws Exception {
        MvcResult result = saveRaw(admin, id, title, content, summary, tagNames, dirPath,
                publishedAt, publishMode, scheduledAt);
        assertEquals(302, result.getResponse().getStatus(), "save " + title);
    }

    private String tagPath(String name) {
        return "/tags/" + name.replace(" ", "%20");
    }

    private static Document parseXml(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static List<String> xmlTexts(Document document, String tag) {
        NodeList nodes = document.getElementsByTagName(tag);
        List<String> result = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            result.add(nodes.item(i).getTextContent());
        }
        return result;
    }

    private static List<String> xmlTextsNs(Document document, String namespace, String tag) {
        NodeList nodes = document.getElementsByTagNameNS(namespace, tag);
        List<String> result = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            result.add(nodes.item(i).getTextContent());
        }
        return result;
    }

    private static String metaContent(String html, String attribute, String name) {
        Matcher matcher = Pattern.compile("<meta\\s+" + attribute + "=\"" + Pattern.quote(name)
                + "\"\\s+content=\"([^\"]*)\"").matcher(html);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static String jsonLd(String html) {
        Matcher matcher = Pattern.compile("<script type=\"application/ld\\+json\">(.*?)</script>",
                Pattern.DOTALL).matcher(html);
        assertTrue(matcher.find(), "article should have JSON-LD");
        return matcher.group(1);
    }

    private static String discoveryBlock(String html) {
        int start = html.indexOf("class=\"post-discovery\"");
        assertTrue(start >= 0, "post page should have discovery block");
        int end = html.indexOf("</article>", start);
        return end > start ? html.substring(start, end) : html.substring(start);
    }

    private static String linkTitle(String block, String marker) {
        Matcher matcher = Pattern.compile(Pattern.quote(marker)
                + "[\\s\\S]*?href=\"/posts/(\\d+)\"[\\s\\S]*?<strong[^>]*>([^<]+)</strong>").matcher(block);
        return matcher.find() ? matcher.group(1) + ":" + matcher.group(2) : null;
    }

    private static List<String> relatedTitles(String block) {
        int start = block.indexOf("class=\"related-posts\"");
        if (start < 0) {
            return List.of();
        }
        String related = block.substring(start);
        Matcher matcher = Pattern.compile("<h3><a href=\"/posts/(\\d+)\"[^>]*>([^<]+)</a></h3>").matcher(related);
        List<String> titles = new ArrayList<>();
        while (matcher.find()) {
            titles.add(matcher.group(1) + ":" + matcher.group(2));
        }
        return titles;
    }

    private long waitUntilVisible(String title) throws Exception {
        long deadline = System.currentTimeMillis() + 4000;
        while (System.currentTimeMillis() < deadline) {
            String home = page("/");
            if (home.contains(title)) {
                return jdbc.queryForObject("SELECT id FROM post WHERE title = ?", Long.class, title);
            }
            Thread.sleep(50);
        }
        assertTrue(page("/").contains(title), "scheduled post should become visible after due time: " + title);
        return jdbc.queryForObject("SELECT id FROM post WHERE title = ?", Long.class, title);
    }

    // ---------------------------------------------------------------- T1 / T2 / T3

    @Test
    void rssAndAtomFeedsExposeLatestPublishedArticlesWithAbsoluteUrlsAndAutoDiscovery() throws Exception {
        LocalDateTime baseTime = LocalDateTime.of(2030, 1, 14, 11, 0);
        long feedPdf = insertPdf("PDF 订阅文章", "PDF 摘要", "资料", false, baseTime.plusMinutes(30), null);
        tagPost(feedPdf, "资料");
        for (int i = 0; i < 22; i++) {
            String title = String.format("订阅文章%02d", i);
            String summary = i == 0 ? "摘要 & <测试>" : "摘要" + i;
            String content = "## 章节\n\n正文内容 [站内](/posts/1) ![图](/media/2026/12/aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa.png)\n\n```java\nint x = 1;\n```";
            insertPost(title, content, summary, "订阅", false, baseTime.minusMinutes(i), null);
        }
        insertPost("草稿订阅文章", "## 草稿\n\n不应出现", "草稿摘要", "订阅", true, baseTime.plusHours(1), null);
        insertPost("定时订阅文章", "## 定时\n\n不应出现", "定时摘要", "订阅", true,
                LocalDateTime.of(2030, 1, 15, 13, 0), LocalDateTime.of(2030, 1, 15, 13, 0));

        MvcResult rssResult = mockMvc.perform(get("/rss.xml")).andExpect(status().isOk()).andReturn();
        assertTrue(rssResult.getResponse().getContentType().contains("rss+xml"));
        String rss = rssResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        Document rssDoc = parseXml(rss);
        List<String> rssTitles = xmlTexts(rssDoc, "title");
        assertEquals(21, rssTitles.size(), "channel title + 20 item titles");
        assertEquals("Roamcattery", rssTitles.get(0));
        assertEquals("PDF 订阅文章", rssTitles.get(1));
        assertEquals("订阅文章00", rssTitles.get(2));
        assertEquals("订阅文章18", rssTitles.get(20));
        List<String> itemTitles = rssTitles.subList(1, rssTitles.size());
        assertFalse(itemTitles.contains("订阅文章19"));
        assertFalse(itemTitles.contains("订阅文章21"));
        assertFalse(itemTitles.contains("草稿订阅文章"));
        assertFalse(itemTitles.contains("定时订阅文章"));
        assertTrue(rss.contains("&amp;")); // XML escaping

        List<String> descriptions = xmlTexts(rssDoc, "description");
        assertTrue(descriptions.contains("摘要 & <测试>"));
        String contentNs = "http://purl.org/rss/1.0/modules/content/";
        List<String> encoded = xmlTextsNs(rssDoc, contentNs, "encoded");
        assertEquals(19, encoded.size(), "20 items: PDF has no content:encoded, rest Markdown full HTML");
        String markdownContent = encoded.stream().filter(s -> s.contains("章节")).findFirst().orElseThrow();
        assertTrue(markdownContent.contains(BASE + "/posts/1"));
        assertTrue(markdownContent.contains(BASE + "/media/2026/12/aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa.png"));
        assertTrue(markdownContent.contains("<pre><code"));

        MvcResult atomResult = mockMvc.perform(get("/atom.xml")).andExpect(status().isOk()).andReturn();
        assertTrue(atomResult.getResponse().getContentType().contains("atom+xml"));
        Document atomDoc = parseXml(atomResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(20, atomDoc.getElementsByTagName("entry").getLength());
        assertEquals(20, xmlTexts(atomDoc, "entry").size());
        List<String> entryTitles = xmlTexts(atomDoc, "title");
        assertEquals("Roamcattery", entryTitles.get(0));
        assertEquals("PDF 订阅文章", entryTitles.get(1));
        assertEquals("订阅文章18", entryTitles.get(20));
        List<String> entryIds = xmlTexts(atomDoc, "id");
        assertTrue(entryIds.stream().anyMatch(id -> id.startsWith(BASE + "/posts/")));
        List<String> atomContents = xmlTexts(atomDoc, "content");
        assertEquals(19, atomContents.size());
        assertTrue(atomContents.stream().anyMatch(c -> c.contains(BASE + "/posts/1")));

        String home = page("/");
        assertTrue(home.contains("application/rss+xml"));
        assertTrue(home.contains("application/atom+xml"));
        assertTrue(home.contains(BASE + "/rss.xml"));
        assertTrue(home.contains(BASE + "/atom.xml"));
        long id = jdbc.queryForObject("SELECT id FROM post WHERE title = '订阅文章00'", Long.class);
        String postPage = page("/posts/" + id);
        assertTrue(postPage.contains("application/rss+xml"));
        assertTrue(postPage.contains("application/atom+xml"));
    }

    @Test
    void archiveSitemapRobotsAndSeoMetadataFollowPublishedScope() throws Exception {
        long p1 = insertPost("SEO 测试文章 & <标题>", "## 内容\n\n正文", "摘要 & <描述>", "Java", false,
                LocalDateTime.of(2030, 1, 10, 10, 0), null);
        tagPost(p1, "SEO标签");
        long p2 = insertPost("十一月文章", "## 内容\n\n正文", "摘要二", "数据库", false,
                LocalDateTime.of(2029, 11, 5, 9, 0), null);
        tagPost(p2, "数据库");
        long p2028 = insertPost("二〇二八文章", "## 内容\n\n正文", "摘要三", "", false,
                LocalDateTime.of(2028, 6, 15, 8, 0), null);
        long pdf = insertPdf("PDF 文章", "PDF 摘要", "资料", false,
                LocalDateTime.of(2029, 10, 1, 8, 0), null);
        long draft = insertPost("草稿 SEO 文章", "## 草稿\n\n秘密", "草稿摘要", "Java", true,
                LocalDateTime.of(2030, 1, 14, 10, 0), null);
        tagPost(draft, "仅草稿标签");
        long scheduled = insertPost("定时 SEO 文章", "## 定时\n\n秘密", "定时摘要", "Java", true,
                LocalDateTime.of(2030, 2, 1, 10, 0), LocalDateTime.of(2030, 2, 1, 10, 0));
        tagPost(scheduled, "定时标签");

        MvcResult archiveResult = getResult("/archive");
        assertEquals(200, archiveResult.getResponse().getStatus());
        String archive = archiveResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(archive.contains("/css/themes/classic.css"));
        assertTrue(archive.contains("theme-classic"));
        assertTrue(archive.contains("data-layout=\"archive\""));
        assertTrue(archive.contains("共 <span>4</span> 篇"));
        assertTrue(archive.indexOf(">2030<") < archive.indexOf(">2029<"));
        assertTrue(archive.indexOf(">2029<") < archive.indexOf(">2028<"));
        assertTrue(archive.contains("1 月"));
        assertTrue(archive.contains("11 月"));
        assertTrue(archive.contains("10 月"));
        assertTrue(archive.contains("SEO 测试文章 &amp; &lt;标题&gt;"));
        assertTrue(archive.contains("/posts/" + p1));
        assertTrue(archive.contains("/posts/" + pdf));
        assertFalse(archive.contains("草稿 SEO 文章"));
        assertFalse(archive.contains("定时 SEO 文章"));
        assertTrue(archive.contains("<link rel=\"canonical\" href=\"" + BASE + "/archive\">"));

        Cookie admin = loginAdmin();
        for (String theme : THEMES) {
            setTheme(admin, theme);
            String themed = page("/archive");
            assertTrue(themed.contains("/css/themes/" + theme + ".css"));
            assertTrue(themed.contains("theme-" + theme));
        }
        setTheme(admin, "classic");

        Document sitemap = parseXml(mockMvc.perform(get("/sitemap.xml")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        List<String> locs = xmlTexts(sitemap, "loc");
        assertTrue(locs.contains(BASE + "/"));
        assertTrue(locs.contains(BASE + "/archive"));
        assertTrue(locs.contains(BASE + "/tags"));
        assertTrue(locs.contains(BASE + "/posts/" + p1));
        assertTrue(locs.contains(BASE + "/posts/" + p2));
        assertTrue(locs.contains(BASE + "/posts/" + p2028));
        assertTrue(locs.contains(BASE + "/posts/" + pdf));
        assertTrue(locs.stream().anyMatch(loc -> loc.startsWith(BASE + "/tags/") && loc.contains("SEO")));
        assertFalse(locs.stream().anyMatch(loc -> loc.contains(String.valueOf(draft))));
        assertFalse(locs.stream().anyMatch(loc -> loc.contains(String.valueOf(scheduled))));
        assertFalse(locs.stream().anyMatch(loc -> loc.contains("仅草稿标签") || loc.contains("定时标签")));
        assertFalse(locs.stream().anyMatch(loc -> loc.contains("/search") || loc.contains("/admin")
                || loc.contains("/files/") || loc.contains("?page=")));
        assertTrue(xmlTexts(sitemap, "lastmod").size() >= 4);

        String robots = mockMvc.perform(get("/robots.txt")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(robots.contains("User-agent: *"));
        assertTrue(robots.contains("Disallow: /admin"));
        assertTrue(robots.contains("Disallow: /search"));
        assertTrue(robots.contains("Sitemap: " + BASE + "/sitemap.xml"));

        String post = page("/posts/" + p1);
        assertTrue(post.contains("<link rel=\"canonical\" href=\"" + BASE + "/posts/" + p1 + "\">"));
        assertEquals("article", metaContent(post, "property", "og:type"));
        assertEquals("SEO 测试文章 &amp; &lt;标题&gt;", metaContent(post, "property", "og:title"));
        assertEquals(BASE + "/posts/" + p1, metaContent(post, "property", "og:url"));
        assertEquals("summary", metaContent(post, "name", "twitter:card"));
        assertNotNull(metaContent(post, "property", "article:published_time"));
        assertTrue(metaContent(post, "property", "article:published_time").startsWith("2030-01-10T10:00:00"));
        assertFalse(post.contains("og:image"));
        JsonNode jsonLdNode = objectMapper.readTree(jsonLd(post));
        assertEquals("BlogPosting", jsonLdNode.get("@type").asText());
        assertEquals("SEO 测试文章 & <标题>", jsonLdNode.get("headline").asText());
        assertEquals("摘要 & <描述>", jsonLdNode.get("description").asText());
        assertEquals(BASE + "/posts/" + p1, jsonLdNode.get("url").asText());
        assertTrue(jsonLdNode.get("datePublished").asText().startsWith("2030-01-10T10:00:00"));
        assertTrue(jsonLdNode.has("dateModified"));
        assertEquals("Roamcattery", jsonLdNode.get("author").get("name").asText());
        assertEquals("Roamcattery", jsonLdNode.get("publisher").get("name").asText());
        assertTrue(jsonLdNode.has("mainEntityOfPage"));

        String home = page("/");
        assertTrue(home.contains("<link rel=\"canonical\" href=\"" + BASE + "/\">"));
        String tags = page("/tags");
        assertTrue(tags.contains("<link rel=\"canonical\" href=\"" + BASE + "/tags\">"));
        String tagPage = rawPage("/tags/SEO标签");
        assertTrue(tagPage.contains("<link rel=\"canonical\" href=\"" + BASE + "/tags/SEO%E6%A0%87%E7%AD%BE\">"));
        String search = page("/search?q=SEO");
        assertTrue(search.contains("<meta name=\"robots\" content=\"noindex,follow\">"));
        assertFalse(search.contains("rel=\"canonical\""));

        jdbc.execute("DELETE FROM post");
        String emptyArchive = page("/archive");
        assertTrue(emptyArchive.contains("还没有已发布文章"));
    }

    // ---------------------------------------------------------------- T4 / T5

    @Test
    void markdownReadingAidsRenderAcrossAllTenThemes() throws Exception {
        String markdown = "## 总体思路\n\n开头段落。\n\n### 实现细节\n\n```java\nint value = 42;\n```\n\n## 总体思路\n\n另一段。";
        String knownPlain = "字".repeat(300) + " hello world";
        long postId = insertRawPost("阅读辅助测试", markdown, knownPlain, "摘要", "Java", false,
                LocalDateTime.of(2030, 1, 10, 10, 0), null);
        tagPost(postId, "性能");
        Cookie admin = loginAdmin();
        for (String theme : THEMES) {
            setTheme(admin, theme);
            String post = page("/posts/" + postId);
            assertTrue(post.contains("/css/themes/" + theme + ".css"), theme);
            assertTrue(post.contains("class=\"post-toc"), "toc for " + theme);
            assertTrue(post.contains("post-toc-desktop"), "desktop toc for " + theme);
            assertTrue(post.contains("post-toc-mobile"), "mobile toc for " + theme);
            assertTrue(post.contains("href=\"#总体思路\""), "toc link for " + theme);
            assertTrue(post.contains("href=\"#实现细节\""), "nested toc link for " + theme);
            assertTrue(post.contains("href=\"#总体思路-2\""), "deduped toc link for " + theme);
            assertTrue(post.contains("<h2 id=\"总体思路\">"), theme);
            assertTrue(post.contains("<h3 id=\"实现细节\">"), theme);
            assertTrue(post.contains("<h2 id=\"总体思路-2\">"), theme);
            assertTrue(post.contains("class=\"copy-code-btn\""), "copy button for " + theme);
            assertTrue(post.contains("data-copy-code"), theme);
            assertTrue(post.contains(">复制</button>"), theme);
            assertTrue(post.contains("class=\"post-discovery\""), "discovery area for " + theme);
            assertTrue(post.contains("约 302 字 · 2 分钟"), "reading info for " + theme);
        }
        setTheme(admin, "classic");
        String post = page("/posts/" + postId);
        assertEquals(2, count(post, "<h2 id=\"总体思路"));
        assertEquals(1, count(post, "<h3 id=\"实现细节\">"));
        assertEquals(1, count(post, "class=\"copy-code-btn\""));
        assertTrue(post.contains("/js/blog.js"));

        long singleHeading = insertRawPost("单标题文章", "## 唯一标题\n\n正文", "中文", "摘要", "", false,
                LocalDateTime.of(2030, 1, 9, 10, 0), null);
        String single = page("/posts/" + singleHeading);
        assertFalse(single.contains("class=\"post-toc"));
        assertFalse(single.contains("copy-code-btn"));
        assertTrue(single.contains("约 2 字 · 1 分钟"));

        long pdfId = insertPdf("PDF 阅读信息", "PDF 摘要", "资料", false,
                LocalDateTime.of(2030, 1, 8, 10, 0), null);
        String pdf = page("/posts/" + pdfId);
        assertTrue(pdf.contains("PDF 文档 · 15 B"));
        assertTrue(pdf.contains("pdf-viewer"));
        assertFalse(pdf.contains("copy-code-btn"));
        assertFalse(pdf.contains("class=\"post-toc"));
    }

    @Test
    void adjacentAndRelatedPostsFollowPublishedRules() throws Exception {
        LocalDateTime base = LocalDateTime.of(2030, 1, 10, 10, 0);
        long a = insertPost("当前文章", "## A\n\n正文", "A", "Java", false, base, null);
        tagPost(a, "Spring", "MySQL");
        long b = insertPost("相关文章B", "## B\n\n正文", "B", "Java", false, base.minusDays(1), null);
        tagPost(b, "Spring");
        long c = insertPost("相关文章C", "## C\n\n正文", "C", "Other", false, base.plusDays(1), null);
        tagPost(c, "Spring", "MySQL");
        long d = insertPost("相关文章D", "## D\n\n正文", "D", "Java", false, base.minusDays(2), null);
        long e = insertPost("相关文章E", "## E\n\n正文", "E", "Other", false, base.plusDays(2), null);
        tagPost(e, "Spring");
        long f = insertPost("最新文章F", "## F\n\n正文", "F", "Other", false, base.plusDays(3), null);
        long draft = insertPost("草稿相关G", "## G\n\n正文", "G", "Java", true, base.plusDays(4), null);
        tagPost(draft, "Spring", "MySQL");
        long scheduled = insertPost("定时相关H", "## H\n\n正文", "H", "Java", true,
                LocalDateTime.of(2030, 1, 16, 10, 0), LocalDateTime.of(2030, 1, 16, 10, 0));
        tagPost(scheduled, "Spring", "MySQL");

        String aPage = page("/posts/" + a);
        String block = discoveryBlock(aPage);
        assertEquals(b + ":相关文章B", linkTitle(block, "post-nav-prev"));
        assertEquals(c + ":相关文章C", linkTitle(block, "post-nav-next"));
        assertEquals(List.of(b + ":相关文章B", c + ":相关文章C", d + ":相关文章D"), relatedTitles(block));
        assertTrue(block.indexOf("相关文章B") < block.indexOf("相关文章C"));
        assertTrue(block.indexOf("相关文章C") < block.indexOf("相关文章D"));
        assertFalse(block.contains("相关文章E"));
        assertFalse(block.contains("最新文章F"));
        assertFalse(block.contains("草稿相关G"));
        assertFalse(block.contains("定时相关H"));
        assertTrue(block.contains("相关文章"));
        assertTrue(block.contains("上一篇"));
        assertTrue(block.contains("下一篇"));

        String fPage = page("/posts/" + f);
        String fBlock = discoveryBlock(fPage);
        assertTrue(fBlock.contains("post-nav-prev"));
        assertFalse(fBlock.contains("post-nav-next"));
        assertEquals(e + ":相关文章E", linkTitle(fBlock, "post-nav-prev"));

        long u1 = insertPost("未分类文章一", "## U1\n\n正文", "U1", "", false, base.minusDays(10), null);
        long u2 = insertPost("未分类文章二", "## U2\n\n正文", "U2", "", false, base.minusDays(9), null);
        long u3 = insertPost("未分类文章三", "## U3\n\n正文", "U3", "", false, base.minusDays(8), null);
        String u2Page = page("/posts/" + u2);
        String u2Block = discoveryBlock(u2Page);
        assertFalse(u2Block.contains("class=\"related-posts\""));
        assertEquals(u1 + ":未分类文章一", linkTitle(u2Block, "post-nav-prev"));
        assertEquals(u3 + ":未分类文章三", linkTitle(u2Block, "post-nav-next"));

        long nullNeighbor = insertPost("孤立文章", "## Z\n\n正文", "Z", "Java", false,
                LocalDateTime.of(2029, 1, 1, 10, 0), null);
        String oldest = page("/posts/" + nullNeighbor);
        String oldestBlock = discoveryBlock(oldest);
        assertFalse(oldestBlock.contains("post-nav-prev"));
        assertTrue(oldestBlock.contains("post-nav-next"));
        assertEquals(u1 + ":未分类文章一", linkTitle(oldestBlock, "post-nav-next"));
    }

    // ---------------------------------------------------------------- T6 / T7 / T8

    @Test
    void imageUploadMediaAccessAndEditorInsertionAreValidated() throws Exception {
        Cookie admin = loginAdmin();
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2};
        byte[] gif = "GIF89a\u0001\u0000\u0001\u0000".getBytes(StandardCharsets.ISO_8859_1);
        byte[] webp = new byte[]{'R', 'I', 'F', 'F', 4, 0, 0, 0, 'W', 'E', 'B', 'P', 1, 2};
        String[][] types = {
                {"photo.png", "image/png", "png"},
                {"photo.jpg", "image/jpeg", "jpg"},
                {"photo.gif", "image/gif", "gif"},
                {"photo.webp", "image/webp", "webp"}
        };
        byte[][] data = {png, jpeg, gif, webp};
        for (int i = 0; i < types.length; i++) {
            MockMultipartFile file = new MockMultipartFile("file", types[i][0], types[i][1], data[i]);
            MvcResult result = mockMvc.perform(multipart("/admin/images/upload").file(file).cookie(admin))
                    .andExpect(status().isOk()).andReturn();
            JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
            String url = node.get("url").asText();
            assertTrue(url.matches("/media/\\d{4}/\\d{2}/[0-9a-f-]{36}\\." + types[i][2] + "$"), url);
            String fileName = url.substring(url.lastIndexOf('/') + 1);
            String[] parts = url.split("/");
            Path stored = Path.of("target/test-uploads-p0/images", parts[2], parts[3], fileName);
            assertTrue(Files.isRegularFile(stored), "stored image file");
            assertTrue(Files.readAllBytes(stored).length == data[i].length);
            MvcResult media = mockMvc.perform(get(url)).andExpect(status().isOk()).andReturn();
            assertTrue(media.getResponse().getContentType().startsWith(types[i][1]));
            assertTrue(media.getResponse().getContentAsString(StandardCharsets.ISO_8859_1).length() > 0);
            assertTrue(media.getResponse().getHeader("Cache-Control").contains("immutable"));
        }

        // unauthenticated upload redirects to login
        MockMultipartFile pngFile = new MockMultipartFile("file", "photo.png", "image/png", png);
        MvcResult unauth = mockMvc.perform(multipart("/admin/images/upload").file(pngFile)).andReturn();
        assertEquals(302, unauth.getResponse().getStatus());
        assertTrue(unauth.getResponse().getRedirectedUrl().contains("/admin/login"));

        // SVG, wrong magic, unsupported extension, oversized
        MockMultipartFile svg = new MockMultipartFile("file", "evil.svg", "image/svg+xml",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".getBytes(StandardCharsets.UTF_8));
        MvcResult svgResult = mockMvc.perform(multipart("/admin/images/upload").file(svg).cookie(admin))
                .andExpect(status().isBadRequest()).andReturn();
        assertTrue(svgResult.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("仅支持"));
        MockMultipartFile fakePng = new MockMultipartFile("file", "fake.png", "image/png",
                "not a png".getBytes(StandardCharsets.UTF_8));
        MvcResult fakeResult = mockMvc.perform(multipart("/admin/images/upload").file(fakePng).cookie(admin))
                .andExpect(status().isBadRequest()).andReturn();
        assertTrue(fakeResult.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("不匹配"));
        MockMultipartFile text = new MockMultipartFile("file", "note.txt", "text/plain",
                "hello".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/admin/images/upload").file(text).cookie(admin))
                .andExpect(status().isBadRequest());
        byte[] big = new byte[10 * 1024 * 1024 + 1];
        System.arraycopy(png, 0, big, 0, png.length);
        MockMultipartFile oversized = new MockMultipartFile("file", "big.png", "image/png", big);
        MvcResult bigResult = mockMvc.perform(multipart("/admin/images/upload").file(oversized).cookie(admin))
                .andExpect(status().isBadRequest()).andReturn();
        assertTrue(bigResult.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("10MB"));
        MockMultipartFile empty = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
        mockMvc.perform(multipart("/admin/images/upload").file(empty).cookie(admin))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/media/2030/01/00000000-0000-0000-0000-000000000000.png"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/media/2030/01/not-a-uuid.png")).andExpect(status().isNotFound());
        mockMvc.perform(get("/media/2030/01/..%2f..%2fsample.pdf")).andExpect(status().isNotFound());

        String newForm = page("/admin/posts/new", admin);
        assertTrue(newForm.contains("id=\"imageUpload\""));
        assertTrue(newForm.contains("/admin/images/upload"));
        assertTrue(newForm.contains("addEventListener('change'"));
        assertTrue(newForm.contains("accept=\"image/jpeg,image/png,image/webp,image/gif\""));
        assertTrue(newForm.contains("name=\"publishMode\""));
        assertTrue(newForm.contains("name=\"scheduledAt\""));

        long pdfId = insertPdf("PDF 表单", "PDF", "资料", false, LocalDateTime.of(2030, 1, 10, 10, 0), null);
        String pdfForm = page("/admin/posts/" + pdfId + "/edit", admin);
        assertFalse(pdfForm.contains("id=\"imageUpload\""));
        assertFalse(pdfForm.contains("addEventListener('change'"));
    }

    @Test
    void imageInsertedIntoMarkdownRendersOnPostPage() throws Exception {
        Cookie admin = loginAdmin();
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 9, 9};
        MockMultipartFile file = new MockMultipartFile("file", "截图.png", "image/png", png);
        MvcResult upload = mockMvc.perform(multipart("/admin/images/upload").file(file).cookie(admin))
                .andExpect(status().isOk()).andReturn();
        String url = objectMapper.readTree(upload.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("url").asText();
        saveRedirect(admin, null, "带图片文章", "## 图片\n\n![截图](" + url + ")", "摘要", "", "",
                "2030-01-15T11:00", "PUBLISH", null);
        long id = jdbc.queryForObject("SELECT id FROM post WHERE title = '带图片文章'", Long.class);
        String post = page("/posts/" + id);
        assertTrue(post.contains("<img src=\"" + url + "\""));
        mockMvc.perform(get(url)).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("image/png")));
    }

    @Test
    void draftPreviewIsAdminOnlyCompleteAndSideEffectFree() throws Exception {
        long published = insertPost("相关已发布文章", "## 已发布\n\n正文", "已发布摘要", "Java", false,
                LocalDateTime.of(2030, 1, 10, 10, 0), null);
        tagPost(published, "预览标签");
        String secret = "草稿私密正文-不应公开泄露";
        String markdown = "## 草稿目录\n\n" + secret + "\n\n### 代码\n\n```java\nSystem.out.println(\"preview\");\n```\n\n![图](/media/2030/01/aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa.png)";
        long draftId = insertPost("草稿预览文章", markdown, "草稿摘要", "Java", true,
                LocalDateTime.of(2030, 1, 12, 10, 0), null);
        tagPost(draftId, "预览标签");
        LocalDateTime before = jdbc.queryForObject("SELECT published_at FROM post WHERE id = ?", LocalDateTime.class, draftId);
        LocalDateTime beforeUpdated = jdbc.queryForObject("SELECT updated_at FROM post WHERE id = ?", LocalDateTime.class, draftId);

        mockMvc.perform(get("/posts/" + draftId)).andExpect(status().isNotFound());
        MvcResult unauth = mockMvc.perform(get("/admin/posts/" + draftId + "/preview")).andReturn();
        assertEquals(302, unauth.getResponse().getStatus());
        assertTrue(unauth.getResponse().getRedirectedUrl().contains("/admin/login"));
        assertFalse(unauth.getResponse().getContentAsString(StandardCharsets.UTF_8).contains(secret));

        Cookie admin = loginAdmin();
        String preview = page("/admin/posts/" + draftId + "/preview", admin);
        assertTrue(preview.contains("草稿预览文章"));
        assertTrue(preview.contains(secret));
        assertTrue(preview.contains("/css/themes/classic.css"));
        assertTrue(preview.contains("class=\"post-toc"));
        assertTrue(preview.contains("href=\"#草稿目录\""));
        assertTrue(preview.contains("copy-code-btn"));
        assertTrue(preview.contains("post-discovery"));
        assertTrue(preview.contains("<img src=\"/media/2030/01/aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa.png\""));
        assertTrue(preview.contains("<meta name=\"robots\" content=\"noindex,nofollow\">"));
        assertTrue(preview.contains("约 "));
        assertTrue(preview.contains(" 字 · "));

        setTheme(admin, "minimal");
        String minimalPreview = page("/admin/posts/" + draftId + "/preview", admin);
        assertTrue(minimalPreview.contains("/css/themes/minimal.css"));
        setTheme(admin, "classic");

        // preview has no side effect on state/timestamps
        Integer draftFlag = jdbc.queryForObject("SELECT draft FROM post WHERE id = ?", Integer.class, draftId);
        assertEquals(1, draftFlag);
        LocalDateTime after = jdbc.queryForObject("SELECT published_at FROM post WHERE id = ?", LocalDateTime.class, draftId);
        assertEquals(before, after);
        assertEquals(beforeUpdated, jdbc.queryForObject("SELECT updated_at FROM post WHERE id = ?", LocalDateTime.class, draftId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE id = ? AND scheduled_at IS NOT NULL", Integer.class, draftId));
        mockMvc.perform(get("/posts/" + draftId)).andExpect(status().isNotFound());

        String adminList = page("/admin", admin);
        assertTrue(adminList.contains("/admin/posts/" + draftId + "/preview"));
        assertTrue(adminList.contains("草稿"));
        String edit = page("/admin/posts/" + draftId + "/edit", admin);
        assertTrue(edit.contains("value=\"DRAFT\" checked=\"checked\""));
        assertTrue(edit.contains("/admin/posts/" + draftId + "/preview"));
        assertTrue(edit.contains("href=\"/admin/posts/" + draftId + "/preview\""));

        String publishedPreview = page("/admin/posts/" + published + "/preview", admin);
        assertTrue(publishedPreview.contains("相关已发布文章"));
        mockMvc.perform(get("/admin/posts/999999/preview").cookie(admin)).andExpect(status().isNotFound());
    }

    @Test
    void scheduledPublishingValidatesHidesPublishesAndCatchesUp() throws Exception {
        Cookie admin = loginAdmin();
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
                + "WHERE table_schema = DATABASE() AND table_name = 'post' AND column_name = 'scheduled_at'", Integer.class));
        scheduledAtMigrator.run(null);
        scheduledAtMigrator.run(null);
        // validation: empty and past schedule times keep form values and do not create a post
        MvcResult emptySchedule = saveRaw(admin, null, "缺时间文章", "## 正文\n\n内容", "摘要", "定时标签", "定时目录",
                "2030-01-15T12:05", "SCHEDULED", null);
        assertEquals(200, emptySchedule.getResponse().getStatus());
        String emptyHtml = emptySchedule.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(emptyHtml.contains("定时发布时间不能为空"));
        assertTrue(emptyHtml.contains("缺时间文章"));
        assertTrue(emptyHtml.contains("## 正文"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE title = '缺时间文章'", Integer.class));

        MvcResult pastSchedule = saveRaw(admin, null, "过去时间文章", "## 正文\n\n内容", "摘要", "", "",
                "2030-01-15T11:00", "SCHEDULED", "2030-01-15T11:59");
        assertEquals(200, pastSchedule.getResponse().getStatus());
        String pastHtml = pastSchedule.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(pastHtml.contains("定时发布时间必须晚于当前时间"));
        assertTrue(pastHtml.contains("过去时间文章"));
        assertTrue(pastHtml.contains("2030-01-15T11:59"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE title = '过去时间文章'", Integer.class));

        // save scheduled post through HTTP
        saveRedirect(admin, null, "定时发布测试", "## 定时标题\n\n定时正文", "定时摘要", "定时标签", "定时目录",
                "2030-01-15T12:05", "SCHEDULED", "2030-01-15T12:05");
        long scheduledId = jdbc.queryForObject("SELECT id FROM post WHERE title = '定时发布测试'", Long.class);
        assertEquals(1, jdbc.queryForObject("SELECT draft FROM post WHERE id = ?", Integer.class, scheduledId));
        assertEquals(LocalDateTime.of(2030, 1, 15, 12, 5),
                jdbc.queryForObject("SELECT scheduled_at FROM post WHERE id = ?", LocalDateTime.class, scheduledId));
        assertEquals(LocalDateTime.of(2030, 1, 15, 12, 5),
                jdbc.queryForObject("SELECT published_at FROM post WHERE id = ?", LocalDateTime.class, scheduledId));

        String adminList = page("/admin", admin);
        assertTrue(adminList.contains("定时发布"));
        assertTrue(adminList.contains("2030-01-15 12:05"));
        assertTrue(adminList.contains("/admin/posts/" + scheduledId + "/preview"));
        String edit = page("/admin/posts/" + scheduledId + "/edit", admin);
        assertTrue(edit.contains("value=\"SCHEDULED\" checked=\"checked\""));
        assertTrue(edit.contains("value=\"2030-01-15T12:05\""));
        assertTrue(page("/admin/posts/" + scheduledId + "/preview", admin).contains("定时发布测试"));

        // scheduled PDF fixture, hidden from public files/posts
        long scheduledPdf = insertPdf("定时PDF", "PDF 摘要", "定时目录", true,
                LocalDateTime.of(2030, 1, 15, 12, 5), LocalDateTime.of(2030, 1, 15, 12, 5));
        mockMvc.perform(get("/files/" + scheduledPdf)).andExpect(status().isNotFound());
        mockMvc.perform(get("/posts/" + scheduledPdf)).andExpect(status().isNotFound());

        String tagEncoded = "定时标签";
        // hidden before due in every public entry
        assertFalse(page("/").contains("定时发布测试"));
        assertFalse(page("/?dir=定时目录").contains("定时发布测试"));
        assertFalse(rawPage("/search?q=定时正文").contains("定时发布测试"));
        assertFalse(page("/tags").contains(tagEncoded));
        mockMvc.perform(get("/tags/{name}", tagEncoded)).andExpect(status().isNotFound());
        assertFalse(page("/archive").contains("定时发布测试"));
        assertFalse(page("/archive").contains("定时PDF"));
        assertFalse(mockMvc.perform(get("/rss.xml")).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8).contains("定时发布测试"));
        assertFalse(mockMvc.perform(get("/atom.xml")).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8).contains("定时发布测试"));
        assertFalse(mockMvc.perform(get("/sitemap.xml")).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8).contains("/posts/" + scheduledId));
        mockMvc.perform(get("/posts/" + scheduledId)).andExpect(status().isNotFound());

        // draft and immediate publish modes clear schedule state
        saveRedirect(admin, null, "草稿清空定时", "## 草稿\n\n内容", "摘要", "", "草稿目录",
                "2030-01-15T12:30", "DRAFT", "2030-01-15T12:30");
        long draftId = jdbc.queryForObject("SELECT id FROM post WHERE title = '草稿清空定时'", Long.class);
        assertEquals(1, jdbc.queryForObject("SELECT draft FROM post WHERE id = ?", Integer.class, draftId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE id = ? AND scheduled_at IS NOT NULL", Integer.class, draftId));
        mockMvc.perform(get("/posts/" + draftId)).andExpect(status().isNotFound());

        saveRedirect(admin, null, "立即发布清空", "## 发布\n\n内容", "摘要", "", "",
                "2030-01-15T12:10", "PUBLISH", "2030-01-15T12:30");
        long publishId = jdbc.queryForObject("SELECT id FROM post WHERE title = '立即发布清空'", Long.class);
        assertEquals(0, jdbc.queryForObject("SELECT draft FROM post WHERE id = ?", Integer.class, publishId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE id = ? AND scheduled_at IS NOT NULL", Integer.class, publishId));
        assertTrue(page("/").contains("立即发布清空"));

        // legacy save without publishMode still publishes immediately
        saveRedirect(admin, null, "旧表单发布", "## 旧\n\n内容", "摘要", "", "",
                "2030-01-15T12:10", null, null);
        long legacyId = jdbc.queryForObject("SELECT id FROM post WHERE title = '旧表单发布'", Long.class);
        assertEquals(0, jdbc.queryForObject("SELECT draft FROM post WHERE id = ?", Integer.class, legacyId));
        assertTrue(page("/").contains("旧表单发布"));

        // editing a scheduled post: to draft clears schedule; to immediate publish resets a future publishedAt
        saveRedirect(admin, null, "改草稿文章", "## 改草稿\n\n内容", "摘要", "", "",
                "2030-01-15T12:10", "SCHEDULED", "2030-01-15T12:10");
        long toDraftId = jdbc.queryForObject("SELECT id FROM post WHERE title = '改草稿文章'", Long.class);
        saveRedirect(admin, toDraftId, "改草稿文章", "## 改草稿\n\n内容", "摘要", "", "",
                "2030-01-15T12:10", "DRAFT", null);
        assertEquals(1, jdbc.queryForObject("SELECT draft FROM post WHERE id = ?", Integer.class, toDraftId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE id = ? AND scheduled_at IS NOT NULL", Integer.class, toDraftId));
        mockMvc.perform(get("/posts/" + toDraftId)).andExpect(status().isNotFound());

        saveRedirect(admin, null, "改立即发布文章", "## 改发布\n\n内容", "摘要", "", "",
                "2030-01-15T12:10", "SCHEDULED", "2030-01-15T12:10");
        long toPublishId = jdbc.queryForObject("SELECT id FROM post WHERE title = '改立即发布文章'", Long.class);
        saveRedirect(admin, toPublishId, "改立即发布文章", "## 改发布\n\n内容", "摘要", "", "",
                "2030-01-15T12:10", "PUBLISH", null);
        assertEquals(0, jdbc.queryForObject("SELECT draft FROM post WHERE id = ?", Integer.class, toPublishId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE id = ? AND scheduled_at IS NOT NULL", Integer.class, toPublishId));
        assertEquals(TEST_NOW, jdbc.queryForObject("SELECT published_at FROM post WHERE id = ?", LocalDateTime.class, toPublishId));
        assertTrue(page("/").contains("改立即发布文章"));

        // reschedule: 12:10 -> 12:20
        saveRedirect(admin, null, "改期文章", "## 改期\n\n内容", "摘要", "", "",
                "2030-01-15T12:10", "SCHEDULED", "2030-01-15T12:10");
        long rescheduleId = jdbc.queryForObject("SELECT id FROM post WHERE title = '改期文章'", Long.class);
        saveRedirect(admin, rescheduleId, "改期文章", "## 改期\n\n内容", "摘要", "", "",
                "2030-01-15T12:20", "SCHEDULED", "2030-01-15T12:20");
        clock.set(LocalDateTime.of(2030, 1, 15, 12, 11));
        Thread.sleep(250);
        assertEquals(1, jdbc.queryForObject("SELECT draft FROM post WHERE id = ?", Integer.class, rescheduleId));
        assertFalse(page("/").contains("改期文章"));
        clock.set(LocalDateTime.of(2030, 1, 15, 12, 21));
        waitUntilVisible("改期文章");
        assertEquals(LocalDateTime.of(2030, 1, 15, 12, 20),
                jdbc.queryForObject("SELECT published_at FROM post WHERE id = ?", LocalDateTime.class, rescheduleId));

        // due time reached: scheduled post and scheduled PDF become public, published_at = scheduled time
        clock.set(LocalDateTime.of(2030, 1, 15, 12, 6));
        waitUntilVisible("定时发布测试");
        assertEquals(0, jdbc.queryForObject("SELECT draft FROM post WHERE id = ?", Integer.class, scheduledId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE id = ? AND scheduled_at IS NOT NULL", Integer.class, scheduledId));
        assertEquals(LocalDateTime.of(2030, 1, 15, 12, 5),
                jdbc.queryForObject("SELECT published_at FROM post WHERE id = ?", LocalDateTime.class, scheduledId));
        String home = page("/");
        assertTrue(home.contains("定时发布测试"));
        String postPage = page("/posts/" + scheduledId);
        assertTrue(postPage.contains("定时正文"));
        assertTrue(rawPage("/search?q=定时正文").contains("定时发布测试"));
        String tagPage = rawPage("/tags/定时标签");
        assertTrue(tagPage.contains("定时发布测试"));
        assertTrue(page("/archive").contains("定时发布测试"));
        assertTrue(page("/archive").contains("定时PDF"));
        assertTrue(mockMvc.perform(get("/rss.xml")).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8).contains("定时发布测试"));
        assertTrue(mockMvc.perform(get("/atom.xml")).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8).contains("定时发布测试"));
        assertTrue(mockMvc.perform(get("/sitemap.xml")).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8).contains("/posts/" + scheduledId));
        mockMvc.perform(get("/files/" + scheduledPdf)).andExpect(status().isOk());
        assertTrue(page("/posts/" + scheduledPdf).contains("定时PDF"));
        String afterList = page("/admin", admin);
        assertTrue(afterList.contains("已发布"));

        // catch-up: a scheduled post already overdue (simulating downtime) is published by the next poll
        long overdue = insertPost("停机补发文章", "## 补发\n\n内容", "摘要", "", true,
                LocalDateTime.of(2030, 1, 15, 11, 0), LocalDateTime.of(2030, 1, 15, 11, 0));
        long deadline = System.currentTimeMillis() + 4000;
        while (System.currentTimeMillis() < deadline
                && jdbc.queryForObject("SELECT draft FROM post WHERE id = ?", Integer.class, overdue) == 1) {
            Thread.sleep(50);
        }
        assertEquals(0, jdbc.queryForObject("SELECT draft FROM post WHERE id = ?", Integer.class, overdue));
        assertEquals(LocalDateTime.of(2030, 1, 15, 11, 0),
                jdbc.queryForObject("SELECT published_at FROM post WHERE id = ?", LocalDateTime.class, overdue));
        assertTrue(page("/").contains("停机补发文章"));
    }

    @Test
    void applicationReadyCatchUpPublishesOverdueScheduledPosts() {
        long overdue = insertPost("启动补发文章", "## 启动补发\n\n内容", "摘要", "", true,
                LocalDateTime.of(2030, 1, 15, 11, 30), LocalDateTime.of(2030, 1, 15, 11, 30));
        scheduledPublishingService.onReady();
        assertEquals(0, jdbc.queryForObject("SELECT draft FROM post WHERE id = ?", Integer.class, overdue));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE id = ? AND scheduled_at IS NOT NULL", Integer.class, overdue));
        assertEquals(LocalDateTime.of(2030, 1, 15, 11, 30),
                jdbc.queryForObject("SELECT published_at FROM post WHERE id = ?", LocalDateTime.class, overdue));
    }

    @Test
    void adminPagesUseLeftSidebarNavigationAndLoginStaysSimple() throws Exception {
        Cookie admin = loginAdmin();
        long postId = insertPost("后台导航测试文章", "## 标题\n\n正文", "摘要", "", false,
                LocalDateTime.of(2030, 1, 10, 10, 0), null);
        String[][] pages = {
                {"/admin/dashboard", "/admin/dashboard"},
                {"/admin", "/admin"},
                {"/admin/posts/new", "/admin/posts/new"},
                {"/admin/posts/" + postId + "/edit", "/admin"},
                {"/admin/upload", "/admin/upload"},
                {"/admin/media", "/admin/media"},
                {"/admin/sync", "/admin/sync"},
                {"/admin/sync/monitor", "/admin/sync"},
                {"/admin/directories", "/admin/directories"},
                {"/admin/tags", "/admin/tags"},
                {"/admin/themes", "/admin/themes"}
        };
        for (String[] entry : pages) {
            String html = page(entry[0], admin);
            assertTrue(html.contains("class=\"admin-shell\""), "admin shell for " + entry[0]);
            assertTrue(html.contains("class=\"admin-sidebar\""), "left sidebar for " + entry[0]);
            assertTrue(html.contains("id=\"adminSidebar\""), "sidebar id for " + entry[0]);
            assertTrue(html.contains("class=\"admin-mobilebar\""), "mobile bar for " + entry[0]);
            assertTrue(html.contains("aria-controls=\"adminSidebar\""), "mobile toggle for " + entry[0]);
            assertTrue(html.contains("/js/admin.js"), "admin js for " + entry[0]);
            assertTrue(html.contains("class=\"admin-footer\""), "admin footer for " + entry[0]);
            assertFalse(html.contains("class=\"site-header\""), "no public header for " + entry[0]);
            assertFalse(html.contains("class=\"admin-actions\""), "no top action bar for " + entry[0]);
            for (String href : List.of("/admin", "/admin/posts/new", "/admin/upload", "/admin/directories",
                    "/admin/tags", "/admin/sync", "/admin/sync/history", "/admin/themes", "/admin/trash",
                    "/admin/dashboard", "/admin/media")) {
                assertTrue(html.contains("href=\"" + href + "\""), entry[0] + " should link to " + href);
            }
            assertTrue(html.contains("action=\"/admin/logout\""), "logout in sidebar for " + entry[0]);
            Matcher active = Pattern.compile("href=\"" + Pattern.quote(entry[1])
                    + "\"[^>]*(?:is-active|aria-current=\"page\")").matcher(html);
            assertTrue(active.find(), entry[0] + " should highlight " + entry[1]);
            Matcher current = Pattern.compile("href=\"[^\"]+\"[^>]*aria-current=\"page\"").matcher(html);
            int activeCount = 0;
            while (current.find()) {
                activeCount++;
            }
            assertEquals(1, activeCount, entry[0] + " should highlight exactly one navigation item");
        }

        String login = rawPage("/admin/login");
        assertTrue(login.contains("admin-login-page"));
        assertTrue(login.contains("class=\"admin-login-card\""));
        assertTrue(login.contains("后台登录"));
        assertTrue(login.contains("action=\"/admin/login\""));
        assertFalse(login.contains("admin-sidebar"));
        assertFalse(login.contains("class=\"site-header\""));
    }

    private int count(String text, String needle) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }
        return count;
    }
}
