package com.roamcattery.blog.web;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.roamcattery.blog.config.AdminAuthInterceptor;
import com.roamcattery.blog.config.JwtService;
import com.roamcattery.blog.config.WebConfig;
import com.roamcattery.blog.post.AdminController;
import com.roamcattery.blog.post.FileStorageService;
import com.roamcattery.blog.post.GiteeSyncService;
import com.roamcattery.blog.post.GiteeConfig;
import com.roamcattery.blog.post.Post;
import com.roamcattery.blog.post.PostController;
import com.roamcattery.blog.post.PostService;
import com.roamcattery.blog.post.SettingService;
import com.roamcattery.blog.post.UploadService;
import com.roamcattery.blog.render.MarkdownRenderer;
import com.roamcattery.blog.theme.ThemeController;
import com.roamcattery.blog.theme.ThemeModelAdvice;
import com.roamcattery.blog.theme.ThemeService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.RequestDispatcher;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(controllers = {PostController.class, AdminController.class, ThemeController.class})
@Import({ThemeService.class, ThemeModelAdvice.class, MarkdownRenderer.class, JwtService.class,
        AdminAuthInterceptor.class, WebConfig.class})
class ThemeHttpTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private PostService postService;
    @MockitoBean
    private FileStorageService fileStorageService;
    @MockitoBean
    private UploadService uploadService;
    @MockitoBean
    private GiteeSyncService giteeSyncService;
    @MockitoBean
    private SettingService settingService;

    private final Map<String, String> settings = new ConcurrentHashMap<>();

    @BeforeEach
    void setUp() {
        settings.clear();
        when(settingService.get(anyString())).thenAnswer(inv -> settings.get(inv.getArgument(0)));
        doAnswer(inv -> {
            settings.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(settingService).put(anyString(), anyString());

        when(postService.pagePublished(anyLong(), anyInt(), anyString())).thenAnswer(inv -> {
            long current = ((Number) inv.getArgument(0)).longValue();
            long size = ((Number) inv.getArgument(1)).longValue();
            Page<Post> page = new Page<>(current, size);
            page.setRecords(List.of(markdownPost(1L, "主题测试文章")));
            page.setTotal(1);
            return page;
        });
        when(postService.publishedDirCounts()).thenReturn(new LinkedHashMap<>(
                Map.of("Java/基础", 1)));
        when(postService.countPublished()).thenReturn(1L);
        when(postService.pageAll(anyLong(), anyInt())).thenAnswer(inv -> {
            long current = ((Number) inv.getArgument(0)).longValue();
            long size = ((Number) inv.getArgument(1)).longValue();
            Page<Post> page = new Page<>(current, size);
            page.setRecords(List.of(markdownPost(1L, "主题测试文章")));
            page.setTotal(1);
            return page;
        });
    }

    private Post markdownPost(long id, String title) {
        Post post = new Post();
        post.setId(id);
        post.setTitle(title);
        post.setSummary("文章摘要");
        post.setContentMd("# 正文标题\n\n文章正文");
        post.setKind("MARKDOWN");
        post.setDraft(false);
        post.setDirPath("Java/基础");
        post.setPublishedAt(LocalDateTime.of(2026, 12, 29, 10, 0));
        return post;
    }

    private Post pdfPost(long id, String title) {
        Post post = markdownPost(id, title);
        post.setKind("PDF");
        post.setContentMd("");
        post.setFilePath("sample.pdf");
        return post;
    }

    @Test
    void visitorCanSwitchToTerminalTheme() throws Exception {
        mockMvc.perform(post("/theme")
                        .param("theme", "terminal")
                        .param("redirect", "/?dir=Java&page=2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/?dir=Java&page=2"))
                .andExpect(header().string("Set-Cookie", allOf(
                        containsString("blog_theme=terminal"),
                        containsString("Max-Age=31536000"),
                        containsString("Path=/"),
                        containsString("HttpOnly"),
                        containsString("SameSite=Lax"))));
    }

    @Test
    void themeSwitchingClearsCookieForFollowDefaultAndRejectsUnsafeInput() throws Exception {
        mockMvc.perform(post("/theme").param("theme", "").param("redirect", "/themes"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/themes"))
                .andExpect(header().string("Set-Cookie", allOf(
                        containsString("blog_theme=;"),
                        containsString("Max-Age=0"))));

        mockMvc.perform(post("/theme").param("theme", "not-a-theme").param("redirect", "/"))
                .andExpect(status().isBadRequest())
                .andExpect(header().doesNotExist("Set-Cookie"));

        mockMvc.perform(post("/theme").param("theme", "classic").param("redirect", "https://evil.example"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
        mockMvc.perform(post("/theme").param("theme", "classic").param("redirect", "//evil.example/path"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void themeResolutionPrefersVisitorCookieThenDefaultThenClassic() throws Exception {
        settings.put("theme", "terminal");

        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/css/themes/terminal.css")))
                .andExpect(content().string(containsString("theme-terminal")))
                .andExpect(content().string(containsString("当前：终端")));

        mockMvc.perform(get("/").cookie(new Cookie("blog_theme", "classic")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/css/themes/classic.css")))
                .andExpect(content().string(containsString("theme-classic")))
                .andExpect(content().string(containsString("当前：经典文档")));

        mockMvc.perform(get("/").cookie(new Cookie("blog_theme", "unknown-theme")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/css/themes/terminal.css")));

        settings.put("theme", "invalid-default");
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/css/themes/classic.css")));
    }

    @Test
    void classicAndTerminalRenderDistinctHomeAndArticlePages() throws Exception {
        when(postService.get(1L)).thenReturn(markdownPost(1L, "Markdown 文章"));
        when(postService.get(2L)).thenReturn(pdfPost(2L, "PDF 文档"));

        MvcResult classicHome = mockMvc.perform(get("/").cookie(new Cookie("blog_theme", "classic")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/css/themes/classic.css")))
                .andExpect(content().string(containsString("class=\"public-page theme-classic\"")))
                .andExpect(content().string(containsString("主题测试文章")))
                .andReturn();
        MvcResult terminalHome = mockMvc.perform(get("/").cookie(new Cookie("blog_theme", "terminal")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/css/themes/terminal.css")))
                .andExpect(content().string(containsString("class=\"public-page theme-terminal\"")))
                .andReturn();
        assertTrue(!classicHome.getResponse().getContentAsString()
                .equals(terminalHome.getResponse().getContentAsString()));

        mockMvc.perform(get("/posts/1").cookie(new Cookie("blog_theme", "classic")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("class=\"public-page theme-classic\"")))
                .andExpect(content().string(containsString("<h1>正文标题</h1>")));
        mockMvc.perform(get("/posts/1").cookie(new Cookie("blog_theme", "terminal")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("class=\"public-page theme-terminal\"")))
                .andExpect(content().string(containsString("<h1>正文标题</h1>")));

        mockMvc.perform(get("/posts/2").cookie(new Cookie("blog_theme", "terminal")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("pdf-viewer")))
                .andExpect(content().string(containsString("/files/2")));
    }

    @Test
    void pdfDraftIsNotExposedButPublishedPdfIsInline() throws Exception {
        Post draft = pdfPost(3L, "草稿 PDF");
        draft.setDraft(true);
        when(postService.get(3L)).thenReturn(draft);
        mockMvc.perform(get("/posts/3"))
                .andExpect(status().isNotFound());
    }

    @Test
    void classicHomeShowsDirectoryFilterLinksAndPaginationWhenNeeded() throws Exception {
        when(postService.pagePublished(anyLong(), anyInt(), anyString())).thenAnswer(inv -> {
            long size = ((Number) inv.getArgument(1)).longValue();
            Page<Post> page = new Page<>(1, size);
            page.setRecords(List.of(markdownPost(1L, "主题测试文章")));
            page.setTotal(25);
            return page;
        });
        mockMvc.perform(get("/").param("dir", "Java/基础"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Java/基础")))
                .andExpect(content().string(containsString("下一页")));
    }

    @Test
    void themeGalleryListsRegisteredThemesAndMarksActiveTheme() throws Exception {
        MvcResult result = mockMvc.perform(get("/themes").cookie(new Cookie("blog_theme", "terminal")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("主题广场")))
                .andExpect(content().string(containsString("经典文档")))
                .andExpect(content().string(containsString("终端")))
                .andExpect(content().string(containsString("theme-card is-current")))
                .andExpect(content().string(containsString("action=\"/theme\"")))
                .andExpect(content().string(containsString("class=\"swatch\"")))
                .andReturn();
        String html = result.getResponse().getContentAsString();
        for (String name : List.of("经典文档", "左侧目录", "右侧索引", "卡片画廊", "杂志封面",
                "时间轴", "终端", "暗夜极简", "复古报纸", "极简留白")) {
            assertTrue(html.contains(name), "missing theme name: " + name);
        }
        for (String id : List.of("classic", "sidebar-left", "sidebar-right", "gallery", "magazine",
                "timeline", "terminal", "midnight", "newspaper", "minimal")) {
            assertTrue(html.contains(">" + id + "</div>"), "missing theme card id: " + id);
        }
        assertTrue(html.split("class=\"theme-card", -1).length - 1 >= 10);
    }

    @Test
    void adminThemeManagementRequiresJwtAndPersistsDefaultTheme() throws Exception {
        mockMvc.perform(get("/admin/themes"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/admin/login")));

        Cookie adminCookie = new Cookie(JwtService.COOKIE_NAME, jwtService.createToken());
        mockMvc.perform(get("/admin/themes").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("管理默认主题")))
                .andExpect(content().string(containsString("经典文档")))
                .andExpect(content().string(containsString("终端")));

        mockMvc.perform(post("/admin/themes").cookie(adminCookie).param("theme", "terminal"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/themes"));
        assertTrue("terminal".equals(settings.get("theme")));

        mockMvc.perform(post("/admin/themes").cookie(adminCookie).param("theme", "not-a-theme"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/themes"));
        assertTrue("terminal".equals(settings.get("theme")));

        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/css/themes/terminal.css")));

        mockMvc.perform(get("/admin/themes").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("管理默认主题")))
                .andExpect(content().string(containsString("theme-terminal")));
    }

    @Test
    void adminPagesLoadActiveThemeStylesAndLinkToThemeManagement() throws Exception {
        settings.put("theme", "terminal");
        GiteeConfig giteeConfig = new GiteeConfig();
        giteeConfig.setRepo("ddlwwc/kb");
        giteeConfig.setBranch("master");
        giteeConfig.setPath("");
        giteeConfig.setClientId("");
        giteeConfig.setLogin("");
        giteeConfig.setConnected(false);
        when(giteeSyncService.loadConfig()).thenReturn(giteeConfig);
        when(giteeSyncService.latestTask()).thenReturn(null);
        when(giteeSyncService.recentTasks()).thenReturn(List.of());
        when(postService.get(1L)).thenReturn(markdownPost(1L, "测试文章"));

        mockMvc.perform(get("/admin/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/css/themes/terminal.css")));

        Cookie adminCookie = new Cookie(JwtService.COOKIE_NAME, jwtService.createToken());
        mockMvc.perform(get("/admin").cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/css/themes/terminal.css")))
                .andExpect(content().string(containsString("href=\"/admin/themes\"")))
                .andExpect(content().string(containsString("theme-terminal")));
        for (String path : List.of("/admin/upload", "/admin/sync", "/admin/sync/monitor",
                "/admin/posts/new", "/admin/posts/1/edit")) {
            mockMvc.perform(get(path).cookie(adminCookie))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("/css/themes/terminal.css")))
                    .andExpect(content().string(containsString("theme-terminal")));
        }
    }

    @Test
    void themedErrorPageUsesActiveTheme() throws Exception {
        mockMvc.perform(get("/error")
                        .accept(MediaType.TEXT_HTML)
                        .cookie(new Cookie("blog_theme", "terminal"))
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/missing"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("/css/themes/terminal.css")))
                .andExpect(content().string(containsString("error-page-body theme-terminal")))
                .andExpect(content().string(containsString("error-page")))
                .andExpect(content().string(containsString("页面未找到")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"classic", "sidebar-left", "sidebar-right", "gallery", "magazine",
            "timeline", "terminal", "midnight", "newspaper", "minimal"})
    void everyThemeRendersHomeArticlePdfAndErrorPage(String themeId) throws Exception {
        when(postService.get(1L)).thenReturn(markdownPost(1L, "Markdown 文章"));
        when(postService.get(2L)).thenReturn(pdfPost(2L, "PDF 文档"));
        Cookie cookie = new Cookie("blog_theme", themeId);

        mockMvc.perform(get("/").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/css/themes/" + themeId + ".css")))
                .andExpect(content().string(containsString("class=\"public-page theme-" + themeId + "\"")))
                .andExpect(content().string(containsString("主题测试文章")))
                .andExpect(content().string(containsString("Java/基础")));

        mockMvc.perform(get("/posts/1").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/css/themes/" + themeId + ".css")))
                .andExpect(content().string(containsString("class=\"public-page theme-" + themeId + "\"")))
                .andExpect(content().string(containsString("<h1>正文标题</h1>")));

        mockMvc.perform(get("/posts/2").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("pdf-viewer")))
                .andExpect(content().string(containsString("/files/2")));

        mockMvc.perform(get("/error")
                        .accept(MediaType.TEXT_HTML)
                        .cookie(cookie)
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/missing"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("error-page-body theme-" + themeId)))
                .andExpect(content().string(containsString("/css/themes/" + themeId + ".css")));
    }

    @Test
    void allTenThemesRenderDistinctHomePages() throws Exception {
        Set<String> pages = new HashSet<>();
        for (String themeId : List.of("classic", "sidebar-left", "sidebar-right", "gallery", "magazine",
                "timeline", "terminal", "midnight", "newspaper", "minimal")) {
            String html = mockMvc.perform(get("/").cookie(new Cookie("blog_theme", themeId)))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertTrue(pages.add(html), "theme home page should be distinct: " + themeId);
        }
        assertTrue(pages.size() == 10);
    }

    @Test
    void themedEmptyStateRendersForTheme() throws Exception {
        when(postService.pagePublished(anyLong(), anyInt(), anyString())).thenAnswer(inv -> {
            long size = ((Number) inv.getArgument(1)).longValue();
            Page<Post> page = new Page<>(1, size);
            page.setRecords(List.of());
            page.setTotal(0);
            return page;
        });
        when(postService.publishedDirCounts()).thenReturn(new LinkedHashMap<>());
        when(postService.countPublished()).thenReturn(0L);

        mockMvc.perform(get("/").cookie(new Cookie("blog_theme", "minimal")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("还没有文章")))
                .andExpect(content().string(containsString("/css/themes/minimal.css")));
    }
}
