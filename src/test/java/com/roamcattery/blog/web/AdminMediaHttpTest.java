package com.roamcattery.blog.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.roamcattery.blog.config.JwtService;
import com.roamcattery.blog.render.MarkdownText;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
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
        "blog.upload-dir=target/test-uploads-media"
})
class AdminMediaHttpTest {

    private static final Path UPLOAD_ROOT = Path.of("target/test-uploads-media");
    private static final byte[] PNG = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 9, 8, 7, 6};

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void clean() throws Exception {
        jdbc.execute("DELETE FROM sync_task");
        jdbc.execute("DELETE FROM post_tag");
        jdbc.execute("DELETE FROM tag");
        jdbc.execute("DELETE FROM directory");
        jdbc.execute("DELETE FROM post");
        jdbc.execute("DELETE FROM site_setting WHERE k <> 'jwt.secret'");
        if (Files.exists(UPLOAD_ROOT)) {
            try (var stream = Files.walk(UPLOAD_ROOT)) {
                stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (Exception ignored) {
                    }
                });
            }
        }
        Files.createDirectories(UPLOAD_ROOT);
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

    private record Uploaded(String url, String relativePath, Path file) {
    }

    private Uploaded upload(Cookie admin, String fileName) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", fileName, "image/png", PNG);
        MvcResult result = mockMvc.perform(multipart("/admin/images/upload").file(file).cookie(admin))
                .andExpect(status().isOk()).andReturn();
        String url = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("url").asText();
        String relative = url.substring("/media/".length());
        Path stored = UPLOAD_ROOT.resolve("images").resolve(relative);
        assertTrue(Files.isRegularFile(stored));
        return new Uploaded(url, relative, stored);
    }

    private long insertPost(String title, String content, boolean draft, LocalDateTime scheduledAt,
                            LocalDateTime deletedAt) {
        jdbc.update("INSERT INTO post (title, summary, content_md, content_text, kind, dir_path, draft, "
                        + "published_at, scheduled_at, deleted_at) VALUES (?, '摘要', ?, ?, 'MARKDOWN', '', ?, ?, ?, ?)",
                title, content, MarkdownText.toPlainText(content), draft ? 1 : 0,
                LocalDateTime.now().minusDays(1), scheduledAt, deletedAt);
        return jdbc.queryForObject("SELECT MAX(id) FROM post WHERE title = ?", Long.class, title);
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

    private static String card(String html, String relativePath) {
        int start = html.indexOf("data-media-path=\"" + relativePath + "\"");
        assertTrue(start >= 0, "media card for " + relativePath);
        int end = html.indexOf("</article>", start);
        return end > start ? html.substring(start, end) : html.substring(start);
    }

    @Test
    void mediaLibraryListsImagesWithReferencesPaginationAndEmptyState() throws Exception {
        Cookie admin = loginAdmin();
        mockMvc.perform(get("/admin/media"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login"));
        mockMvc.perform(post("/admin/media/delete").param("paths", "x"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login"));
        String empty = page("/admin/media", admin);
        assertTrue(empty.contains("class=\"admin-sidebar\""));
        assertTrue(Pattern.compile("href=\"/admin/media\"[^>]*aria-current=\"page\"").matcher(empty).find());
        assertTrue(empty.contains("还没有上传图片"));
        assertFalse(empty.contains("type=\"file\""), "media library has no upload control");

        List<Uploaded> uploads = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            uploads.add(upload(admin, String.format("photo%02d.png", i)));
            // deterministic upload times: uploads[0] newest .. uploads[24] oldest
            Files.setLastModifiedTime(uploads.get(i).file(),
                    FileTime.from(Instant.parse("2030-01-01T00:00:00Z").minusSeconds(i)));
        }
        Uploaded first = uploads.get(0);
        Uploaded second = uploads.get(1);
        Uploaded third = uploads.get(2);
        Uploaded oldest = uploads.get(24);

        insertPost("已发布引用", "![图](" + first.url + ") 再引用一次 " + first.url, false, null, null);
        insertPost("草稿引用", first.url + " " + second.url, true, null, null);
        insertPost("定时引用", first.url, true, LocalDateTime.of(2031, 1, 1, 10, 0), null);
        insertPost("回收站引用", first.url + " " + second.url, false, null, LocalDateTime.now().minusMinutes(5));

        String library = page("/admin/media", admin);
        assertTrue(library.contains("共 <strong>25</strong> 张已上传图片"));
        assertEquals(24, count(library, "class=\"media-card\""));
        assertFalse(library.contains("data-media-path=\"" + oldest.relativePath + "\""));
        assertTrue(library.contains(oldest.relativePath) == false);
        assertTrue(library.contains("page=2"));
        assertFalse(library.contains("type=\"file\""), "media library has no upload control");

        String firstCard = card(library, first.relativePath);
        String secondCard = card(library, second.relativePath);
        String thirdCard = card(library, third.relativePath);
        assertTrue(firstCard.contains("data-reference-count=\"4\""), "first image includes draft/scheduled/trash refs");
        assertTrue(firstCard.contains("被 4 篇文章引用"));
        assertTrue(firstCard.contains("data-copy-media-url=\"" + first.url + "\""));
        assertTrue(secondCard.contains("data-reference-count=\"2\""));
        assertTrue(secondCard.contains("data-copy-media-url=\"" + second.url + "\""));
        assertTrue(thirdCard.contains("data-reference-count=\"0\""));
        assertTrue(thirdCard.contains("未被引用，可删除"));
        assertTrue(thirdCard.contains("data-copy-media-url=\"" + third.url + "\""));
        assertTrue(library.indexOf(first.relativePath) < library.indexOf(second.relativePath), "newest upload first");

        String page2 = page("/admin/media?page=2", admin);
        assertEquals(1, count(page2, "class=\"media-card\""));
        assertTrue(page2.contains("data-media-path=\"" + oldest.relativePath + "\""));
        assertTrue(page2.contains(oldest.url));
    }

    @Test
    void deleteMediaOnlyRemovesUnreferencedImagesAndHandlesMixedRequests() throws Exception {
        Cookie admin = loginAdmin();
        Uploaded a = upload(admin, "a.png");
        Uploaded b = upload(admin, "b.png");
        Uploaded c = upload(admin, "c.png");
        Uploaded d = upload(admin, "d.png");
        long trashed = insertPost("回收站引用B", "见 " + b.url, false, null, LocalDateTime.now().minusMinutes(2));
        insertPost("已发布引用A", a.url + " 和 " + a.url, false, null, null);

        String before = page("/admin/media", admin);
        assertTrue(card(before, a.relativePath).contains("data-reference-count=\"1\""));
        assertTrue(card(before, b.relativePath).contains("data-reference-count=\"1\""));
        assertTrue(card(before, c.relativePath).contains("data-reference-count=\"0\""));
        assertTrue(card(before, d.relativePath).contains("data-reference-count=\"0\""));

        String missing = "2030/01/11111111-1111-1111-1111-111111111111.png";
        mockMvc.perform(post("/admin/media/delete").cookie(admin)
                        .param("paths", a.relativePath, c.relativePath, "../etc/passwd", missing))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/media"))
                .andExpect(flash().attribute("msg", containsString("已删除 1")))
                .andExpect(flash().attribute("msg", containsString("被引用跳过 1")))
                .andExpect(flash().attribute("msg", containsString("无效或不存在 2")))
                .andExpect(flash().attribute("errors", hasItem(containsString("被 1 篇文章引用"))));
        assertFalse(Files.exists(c.file), "unreferenced image file deleted");
        assertTrue(Files.isRegularFile(a.file), "referenced image file retained");
        mockMvc.perform(get(c.url)).andExpect(status().isNotFound());
        mockMvc.perform(get(a.url)).andExpect(status().isOk());
        String after = page("/admin/media", admin);
        assertFalse(after.contains(c.url));
        assertTrue(after.contains(a.url));
        assertTrue(card(after, a.relativePath).contains("data-reference-count=\"1\""));

        // after permanently deleting the trashed post, B becomes unreferenced
        mockMvc.perform(post("/admin/trash/" + trashed + "/delete").cookie(admin))
                .andExpect(status().is3xxRedirection());
        String afterTrash = page("/admin/media", admin);
        assertTrue(card(afterTrash, b.relativePath).contains("data-reference-count=\"0\""));
        mockMvc.perform(post("/admin/media/delete").cookie(admin).param("paths", b.relativePath))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("msg", containsString("已删除 1")));
        assertFalse(Files.exists(b.file));
        mockMvc.perform(get(b.url)).andExpect(status().isNotFound());

        // mixed batch: delete unreferenced D, skip referenced A
        mockMvc.perform(post("/admin/media/delete").cookie(admin).param("paths", d.relativePath, a.relativePath))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("msg", containsString("已删除 1")))
                .andExpect(flash().attribute("msg", containsString("被引用跳过 1")));
        assertFalse(Files.exists(d.file));
        mockMvc.perform(get(d.url)).andExpect(status().isNotFound());
        assertTrue(Files.isRegularFile(a.file));
        mockMvc.perform(get(a.url)).andExpect(status().isOk());

        // empty request -> error and no changes
        mockMvc.perform(post("/admin/media/delete").cookie(admin))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errors", hasItem(containsString("请先选择"))));
        assertTrue(Files.isRegularFile(a.file));
    }
}
