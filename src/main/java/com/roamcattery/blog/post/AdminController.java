package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.roamcattery.blog.config.JwtService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import com.roamcattery.blog.theme.ThemeService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/admin")
public class AdminController {

    private static final String SESSION_OAUTH_STATE = "GITEE_OAUTH_STATE";
    private static final String SESSION_OAUTH_REDIRECT_URI = "GITEE_OAUTH_REDIRECT_URI";

    private final PostService postService;
    private final TagService tagService;
    private final DirectoryService directoryService;
    private final FileStorageService fileStorageService;
    private final UploadService uploadService;
    private final GiteeSyncService giteeSyncService;
    private final JwtService jwtService;
    private final PostViewService postViewService;
    private final ThemeService themeService;
    private final Clock clock;
    private final String adminPassword;
    private final int pageSize;

    public AdminController(PostService postService,
                           TagService tagService,
                           DirectoryService directoryService,
                           FileStorageService fileStorageService,
                           UploadService uploadService,
                           GiteeSyncService giteeSyncService,
                           JwtService jwtService,
                           PostViewService postViewService,
                           ThemeService themeService,
                           Clock clock,
                           @Value("${blog.admin.password:}") String adminPassword,
                           @Value("${blog.page-size:12}") int pageSize) {
        this.postService = postService;
        this.tagService = tagService;
        this.directoryService = directoryService;
        this.fileStorageService = fileStorageService;
        this.uploadService = uploadService;
        this.giteeSyncService = giteeSyncService;
        this.jwtService = jwtService;
        this.postViewService = postViewService;
        this.themeService = themeService;
        this.clock = clock;
        this.adminPassword = adminPassword;
        this.pageSize = pageSize;
    }

    @GetMapping("/login")
    public String loginPage(HttpServletRequest request) {
        if (jwtService.isAuthenticated(request)) {
            return "redirect:/admin";
        }
        return "admin/login";
    }

    @PostMapping("/login")
    public String login(@RequestParam String password, HttpServletResponse response, Model model) {
        if (adminPassword.isBlank()) {
            model.addAttribute("error", "后台未启用：请先配置 BLOG_ADMIN_PASSWORD");
            return "admin/login";
        }
        if (MessageDigest.isEqual(adminPassword.getBytes(StandardCharsets.UTF_8),
                password.getBytes(StandardCharsets.UTF_8))) {
            response.addHeader(HttpHeaders.SET_COOKIE, jwtService.issueCookie(jwtService.createToken()));
            return "redirect:/admin";
        }
        model.addAttribute("error", "口令不正确");
        return "admin/login";
    }

    @PostMapping("/logout")
    public String logout(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, jwtService.clearCookie());
        return "redirect:/";
    }

    @GetMapping
    public String list(@RequestParam(defaultValue = "1") long page,
                       @RequestParam(required = false) String q,
                       Model model) {
        String keyword = q == null ? "" : q.trim();
        IPage<Post> result = keyword.isEmpty()
                ? postService.pageAll(Math.max(1, page), pageSize)
                : postService.searchAll(keyword, Math.max(1, page), pageSize);
        tagService.fillTags(result.getRecords());
        model.addAttribute("page", result);
        model.addAttribute("q", keyword);
        return "admin/list";
    }

    @GetMapping("/posts/new")
    public String newPost(Model model) {
        Post post = new Post();
        post.setPublishedAt(LocalDateTime.now().withSecond(0).withNano(0));
        model.addAttribute("post", post);
        model.addAttribute("tagNames", "");
        model.addAttribute("publishMode", "PUBLISH");
        addFormOptions(model);
        return "admin/form";
    }

    @GetMapping("/posts/{id}/edit")
    public String edit(@PathVariable long id, Model model) {
        Post post = postService.get(id);
        if (post == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        List<Tag> tags = tagService.tagsOfPost(id);
        post.setTags(tags);
        model.addAttribute("post", post);
        model.addAttribute("tagNames", tags.stream().map(Tag::getName).reduce((a, b) -> a + ", " + b).orElse(""));
        model.addAttribute("publishMode", post.getPublishMode());
        addFormOptions(model);
        return "admin/form";
    }

    @PostMapping("/posts/save")
    public String save(Post post,
                       @RequestParam(required = false) String tagNames,
                       @RequestParam(required = false) String publishMode,
                       Model model) {
        Post existing = post.getId() == null ? null : postService.get(post.getId());
        if (post.getId() != null && existing == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        boolean pdf = existing != null && existing.isPdf();
        if (pdf) {
            post.setKind("PDF");
        }
        PublishMode mode = (publishMode == null || publishMode.isBlank())
                ? (post.isDraft() ? PublishMode.DRAFT : PublishMode.PUBLISH)
                : PublishMode.parse(publishMode);
        if (mode == null) {
            return formError(post, tagNames, "PUBLISH", "无效的发布方式", model);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (mode == PublishMode.SCHEDULED) {
            if (post.getScheduledAt() == null) {
                return formError(post, tagNames, mode.name(), "定时发布时间不能为空", model);
            }
            if (!post.getScheduledAt().isAfter(now)) {
                return formError(post, tagNames, mode.name(), "定时发布时间必须晚于当前时间", model);
            }
        }
        String rawDir = post.getDirPath() == null ? "" : post.getDirPath();
        String normalizedDir;
        List<String> parsedTags;
        try {
            normalizedDir = directoryService.normalize(rawDir);
            parsedTags = tagService.parseNames(tagNames);
        } catch (IllegalArgumentException e) {
            return formError(post, tagNames, mode.name(), e.getMessage(), model);
        }
        if (post.getTitle() == null || post.getTitle().isBlank()) {
            return formError(post, tagNames, mode.name(), "标题不能为空", model);
        }
        if (!pdf && (post.getContentMd() == null || post.getContentMd().isBlank())) {
            return formError(post, tagNames, mode.name(), "正文不能为空", model);
        }
        post.setTitle(post.getTitle().trim());
        post.setDirPath(directoryService.ensureDirectories(normalizedDir));
        if (pdf) {
            post.setKind(existing.getKind());
            post.setFilePath(existing.getFilePath());
            post.setSourcePath(existing.getSourcePath());
            post.setContentMd(existing.getContentMd());
        } else {
            post.setKind("MARKDOWN");
            post.setContentMd(post.getContentMd().trim());
            post.setSourcePath(existing == null ? null : existing.getSourcePath());
        }
        if (post.getSummary() != null) {
            post.setSummary(post.getSummary().trim());
        }
        if (mode == PublishMode.SCHEDULED) {
            post.setScheduledAt(post.getScheduledAt().withSecond(0).withNano(0));
            post.setPublishedAt(post.getScheduledAt());
            post.setDraft(true);
        } else if (mode == PublishMode.DRAFT) {
            post.setDraft(true);
            post.setScheduledAt(null);
        } else {
            if (post.getPublishedAt() == null || post.getPublishedAt().isAfter(now)) {
                post.setPublishedAt(now.withSecond(0).withNano(0));
            }
            post.setDraft(false);
            post.setScheduledAt(null);
        }
        postService.save(post);
        tagService.assignTags(post.getId(), parsedTags);
        return "redirect:/admin";
    }

    @GetMapping("/posts/{id}/preview")
    public String preview(@PathVariable long id, Model model) {
        Post post = postService.get(id);
        if (post == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        postViewService.fillPreview(model, post);
        return themeService.postTemplate();
    }

    @PostMapping("/posts/{id}/delete")
    public String delete(@PathVariable long id, RedirectAttributes redirect) {
        Post post = postService.get(id);
        if (post == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        postService.softDelete(id, LocalDateTime.now(clock));
        redirect.addFlashAttribute("msg", "已移入回收站");
        return "redirect:/admin";
    }

    @GetMapping("/trash")
    public String trash(@RequestParam(defaultValue = "1") long page, Model model) {
        IPage<Post> result = postService.pageTrash(Math.max(1, page), pageSize);
        tagService.fillTags(result.getRecords());
        model.addAttribute("page", result);
        return "admin/trash";
    }

    @PostMapping("/trash/{id}/restore")
    public String restore(@PathVariable long id, RedirectAttributes redirect) {
        PostService.RestoreOutcome outcome = postService.restore(id, LocalDateTime.now(clock));
        if (outcome == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        redirect.addFlashAttribute("msg", outcome.scheduledExpired()
                ? "定时时间已过，已恢复为草稿"
                : "文章已恢复");
        return "redirect:/admin/trash";
    }

    @PostMapping("/trash/{id}/delete")
    public String permanentDelete(@PathVariable long id, RedirectAttributes redirect) {
        Post post = postService.getTrashed(id);
        if (post == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        deletePermanently(post);
        redirect.addFlashAttribute("msg", "已永久删除文章");
        return "redirect:/admin/trash";
    }

    @PostMapping("/trash/empty")
    public String emptyTrash(RedirectAttributes redirect) {
        List<Post> trashed = postService.trashedPosts();
        for (Post post : trashed) {
            deletePermanently(post);
        }
        redirect.addFlashAttribute("msg", "已清空回收站，永久删除 " + trashed.size() + " 篇文章");
        return "redirect:/admin/trash";
    }

    private void deletePermanently(Post post) {
        postService.delete(post.getId());
        if (post.isPdf()) {
            fileStorageService.delete(post.getFilePath());
        }
    }

    @GetMapping("/upload")
    public String uploadPage() {
        return "admin/upload";
    }

    @PostMapping("/upload")
    public String upload(@RequestParam(value = "files", required = false) MultipartFile[] files,
                         RedirectAttributes redirect) {
        UploadService.Result result = uploadService.upload(files);
        String msg;
        if (result.created() == 0 && result.errors().isEmpty()) {
            msg = "请选择要上传的文件";
        } else {
            msg = "上传完成：成功 " + result.created() + " 篇"
                    + (result.failed() > 0 ? "，失败 " + result.failed() + " 个" : "");
        }
        redirect.addFlashAttribute("msg", msg);
        redirect.addFlashAttribute("errors", result.errors());
        return "redirect:/admin/upload";
    }

    @GetMapping("/sync")
    public String syncPage(HttpServletRequest request, Model model) {
        model.addAttribute("config", giteeSyncService.loadConfig());
        model.addAttribute("redirectUri", redirectUri(request));
        return "admin/sync";
    }

    @PostMapping("/sync/config")
    public String saveSyncConfig(@RequestParam String repo,
                                 @RequestParam(required = false) String branch,
                                 @RequestParam(required = false) String path,
                                 @RequestParam(required = false) String clientId,
                                 @RequestParam(required = false) String clientSecret,
                                 RedirectAttributes redirect) {
        giteeSyncService.saveConfig(repo, branch, path);
        giteeSyncService.saveOAuthConfig(clientId, clientSecret);
        redirect.addFlashAttribute("msg", "Gitee 配置已保存");
        return "redirect:/admin/sync";
    }

    @PostMapping("/gitee/authorize")
    public String giteeAuthorize(@RequestParam String repo,
                                 @RequestParam(required = false) String branch,
                                 @RequestParam(required = false) String path,
                                 @RequestParam(required = false) String clientId,
                                 @RequestParam(required = false) String clientSecret,
                                 HttpServletRequest request, HttpSession session,
                                 RedirectAttributes redirect) {
        giteeSyncService.saveConfig(repo, branch, path);
        giteeSyncService.saveOAuthConfig(clientId, clientSecret);
        String redirectUri = redirectUri(request);
        try {
            String state = UUID.randomUUID().toString().replace("-", "");
            String url = giteeSyncService.authorizeUrl(redirectUri, state);
            session.setAttribute(SESSION_OAUTH_STATE, state);
            session.setAttribute(SESSION_OAUTH_REDIRECT_URI, redirectUri);
            return "redirect:" + url;
        } catch (IllegalStateException e) {
            redirect.addFlashAttribute("errors", List.of(e.getMessage()));
            return "redirect:/admin/sync";
        }
    }

    @GetMapping("/gitee/callback")
    public String giteeCallback(@RequestParam(required = false) String code,
                                @RequestParam(required = false) String state,
                                @RequestParam(required = false) String error,
                                @RequestParam(required = false) String error_description,
                                HttpSession session, RedirectAttributes redirect) {
        Object expectedState = session.getAttribute(SESSION_OAUTH_STATE);
        Object storedRedirectUri = session.getAttribute(SESSION_OAUTH_REDIRECT_URI);
        session.removeAttribute(SESSION_OAUTH_STATE);
        session.removeAttribute(SESSION_OAUTH_REDIRECT_URI);
        if (error != null && !error.isBlank()) {
            redirect.addFlashAttribute("errors", List.of("Gitee 授权未完成：" + error
                    + (error_description == null || error_description.isBlank() ? "" : " " + error_description)));
            return "redirect:/admin/sync";
        }
        if (code == null || code.isBlank() || expectedState == null
                || !expectedState.equals(state) || storedRedirectUri == null) {
            redirect.addFlashAttribute("errors", List.of("Gitee 授权回调校验失败，请重新点击授权"));
            return "redirect:/admin/sync";
        }
        try {
            String login = giteeSyncService.exchangeCode(code, storedRedirectUri.toString());
            redirect.addFlashAttribute("msg", "Gitee 授权成功" + (login.isBlank() ? "" : "，已登录：" + login));
        } catch (Exception e) {
            String message = e.getMessage();
            redirect.addFlashAttribute("errors", List.of(message == null || message.isBlank() ? "Gitee 授权失败" : message));
        }
        return "redirect:/admin/sync";
    }

    @PostMapping("/gitee/disconnect")
    public String giteeDisconnect(RedirectAttributes redirect) {
        giteeSyncService.clearTokens();
        redirect.addFlashAttribute("msg", "已取消 Gitee 登录/授权");
        return "redirect:/admin/sync";
    }

    @PostMapping("/gitee/token")
    public String giteeTokenLogin(@RequestParam(required = false) String token, RedirectAttributes redirect) {
        try {
            String login = giteeSyncService.loginWithToken(token);
            redirect.addFlashAttribute("msg", "Gitee 令牌登录成功"
                    + (login.isBlank() ? "" : "，已登录：" + login));
        } catch (Exception e) {
            String message = e.getMessage();
            redirect.addFlashAttribute("errors", List.of(
                    message == null || message.isBlank() ? "Gitee 令牌登录失败" : message));
        }
        return "redirect:/admin/sync";
    }

    @PostMapping("/sync")
    public String sync(RedirectAttributes redirect) {
        try {
            SyncTask task = giteeSyncService.startSync();
            return "redirect:/admin/sync/monitor?task=" + task.getId();
        } catch (IllegalStateException e) {
            redirect.addFlashAttribute("errors", List.of(e.getMessage()));
            return "redirect:/admin/sync";
        }
    }

    @GetMapping("/sync/monitor")
    public String syncMonitor(@RequestParam(required = false) String task, Model model) {
        SyncTask selected = task == null || task.isBlank()
                ? giteeSyncService.latestTask()
                : giteeSyncService.getTask(task);
        if (selected == null) {
            selected = giteeSyncService.latestTask();
        }
        model.addAttribute("task", selected);
        model.addAttribute("tasks", giteeSyncService.recentTasks());
        return "admin/sync-monitor";
    }

    @GetMapping("/sync/history")
    public String syncHistory(Model model) {
        model.addAttribute("tasks", giteeSyncService.historyTasks());
        return "admin/sync-history";
    }

    @GetMapping("/sync/tasks/{id}")
    @ResponseBody
    public SyncTask syncTask(@PathVariable String id) {
        SyncTask task = giteeSyncService.getTask(id);
        if (task == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return task;
    }

    private void addFormOptions(Model model) {
        model.addAttribute("allTags", tagService.findAll());
        model.addAttribute("directoryPaths", directoryService.allPaths());
    }

    private String formError(Post post, String tagNames, String publishMode, String error, Model model) {
        model.addAttribute("error", error);
        model.addAttribute("tagNames", tagNames == null ? "" : tagNames);
        model.addAttribute("publishMode", publishMode == null ? post.getPublishMode() : publishMode);
        addFormOptions(model);
        return "admin/form";
    }

    private static String redirectUri(HttpServletRequest request) {
        String scheme = request.getScheme();
        int port = request.getServerPort();
        boolean defaultPort = ("http".equals(scheme) && port == 80)
                || ("https".equals(scheme) && port == 443);
        return scheme + "://" + request.getServerName() + (defaultPort ? "" : ":" + port)
                + request.getContextPath() + "/admin/gitee/callback";
    }
}
