package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Service
public class GiteeSyncService {

    private static final String KEY_REPO = "gitee.repo";
    private static final String KEY_BRANCH = "gitee.branch";
    private static final String KEY_PATH = "gitee.path";
    private static final String KEY_CLIENT_ID = "gitee.client_id";
    private static final String KEY_CLIENT_SECRET = "gitee.client_secret";
    private static final String KEY_ACCESS_TOKEN = "gitee.access_token";
    private static final String KEY_REFRESH_TOKEN = "gitee.refresh_token";
    private static final String KEY_EXPIRES_AT = "gitee.expires_at";
    private static final String KEY_LOGIN = "gitee.login";
    private static final String KEY_AUTO_SYNC_INTERVAL = "gitee.auto_sync_interval";
    private static final String DEFAULT_REPO = "ddlwwc/roamcattery-blog";
    private static final String DEFAULT_BRANCH = "master";
    private static final String DEFAULT_PATH = "posts";
    private static final String OAUTH_AUTHORIZE_URL = "https://gitee.com/oauth/authorize";
    private static final String OAUTH_TOKEN_URL = "https://gitee.com/oauth/token";
    private static final String OAUTH_SCOPE = "projects user_info";
    private static final int MAX_HISTORY_TASKS = 50;
    private static final int MONITOR_RECENT_TASKS = 10;

    private final SettingService settings;
    private final PostService postService;
    private final DirectoryService directoryService;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final RestClient oauthClient;
    private final SyncTaskMapper syncTaskMapper;
    private final Clock clock;
    private final int syncThreads;
    private final String apiBase;
    private final ExecutorService taskExecutor = Executors.newSingleThreadExecutor(
            runnable -> daemonThread(runnable, "gitee-sync-task"));

    public GiteeSyncService(SettingService settings, PostService postService,
                            DirectoryService directoryService, ObjectMapper objectMapper,
                            SyncTaskMapper syncTaskMapper, Clock clock,
                            @Value("${blog.gitee.sync-threads:6}") int syncThreads,
                            @Value("${blog.gitee.api-base:https://gitee.com/api/v5}") String apiBase) {
        this.settings = settings;
        this.postService = postService;
        this.directoryService = directoryService;
        this.objectMapper = objectMapper;
        this.syncTaskMapper = syncTaskMapper;
        this.clock = clock;
        this.syncThreads = Math.max(1, Math.min(16, syncThreads));
        this.apiBase = apiBase.endsWith("/") ? apiBase.substring(0, apiBase.length() - 1) : apiBase;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .build();
        this.oauthClient = RestClient.builder()
                .requestFactory(factory)
                .build();
    }

    public GiteeConfig loadConfig() {
        GiteeConfig config = new GiteeConfig();
        config.setRepo(orDefault(settings.get(KEY_REPO), DEFAULT_REPO));
        config.setBranch(orDefault(settings.get(KEY_BRANCH), DEFAULT_BRANCH));
        String savedPath = settings.get(KEY_PATH);
        config.setPath(savedPath == null ? DEFAULT_PATH : savedPath);
        config.setClientId(orDefault(settings.get(KEY_CLIENT_ID), ""));
        String clientSecret = settings.get(KEY_CLIENT_SECRET);
        config.setClientSecretConfigured(clientSecret != null && !clientSecret.isBlank());
        String accessToken = settings.get(KEY_ACCESS_TOKEN);
        config.setConnected(accessToken != null && !accessToken.isBlank());
        config.setLogin(orDefault(settings.get(KEY_LOGIN), ""));
        AutoSyncInterval autoSync = autoSyncInterval();
        config.setAutoSyncInterval(autoSync.name());
        config.setAutoSyncLabel(autoSync.getLabel());
        return config;
    }

    public AutoSyncInterval autoSyncInterval() {
        return AutoSyncInterval.parse(settings.get(KEY_AUTO_SYNC_INTERVAL));
    }

    public AutoSyncInterval saveAutoSyncInterval(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        AutoSyncInterval interval = null;
        for (AutoSyncInterval candidate : AutoSyncInterval.values()) {
            if (candidate.name().equals(value)) {
                interval = candidate;
                break;
            }
        }
        if (interval == null) {
            throw new IllegalArgumentException("无效的自动同步间隔");
        }
        settings.put(KEY_AUTO_SYNC_INTERVAL, interval.name());
        return interval;
    }

    public boolean canAutoSync() {
        GiteeConfig config = loadConfig();
        String repo = config.getRepo() == null ? "" : config.getRepo().trim();
        if (!repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) {
            return false;
        }
        String token = settings.get(KEY_ACCESS_TOKEN);
        return token != null && !token.isBlank();
    }

    public boolean hasRunningTask() {
        return syncTaskMapper.countRunning() > 0;
    }

    public LocalDateTime latestScheduledStartedAt() {
        return syncTaskMapper.selectLatestScheduledStartedAt();
    }

    public void saveConfig(String repo, String branch, String path) {
        settings.put(KEY_REPO, repo == null ? "" : repo.trim());
        settings.put(KEY_BRANCH, branch == null ? "" : branch.trim());
        settings.put(KEY_PATH, normalizeDir(path));
    }

    public void saveOAuthConfig(String clientId, String clientSecret) {
        String newClientId = clientId == null ? "" : clientId.trim();
        String oldClientId = orDefault(settings.get(KEY_CLIENT_ID), "");
        boolean changed = !Objects.equals(oldClientId, newClientId);
        settings.put(KEY_CLIENT_ID, newClientId);
        if (clientSecret != null && !clientSecret.isBlank()) {
            String newSecret = clientSecret.trim();
            String oldSecret = settings.get(KEY_CLIENT_SECRET);
            changed = changed || !Objects.equals(oldSecret, newSecret);
            settings.put(KEY_CLIENT_SECRET, newSecret);
        }
        if (changed) {
            clearTokens();
        }
    }

    public void clearTokens() {
        settings.put(KEY_ACCESS_TOKEN, "");
        settings.put(KEY_REFRESH_TOKEN, "");
        settings.put(KEY_EXPIRES_AT, "0");
        settings.put(KEY_LOGIN, "");
    }

    public String authorizeUrl(String redirectUri, String state) {
        String clientId = settings.get(KEY_CLIENT_ID);
        String clientSecret = settings.get(KEY_CLIENT_SECRET);
        if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()) {
            throw new IllegalStateException("请先填写并保存 Gitee Client ID 和 Client Secret");
        }
        return OAUTH_AUTHORIZE_URL
                + "?client_id=" + encode(clientId)
                + "&redirect_uri=" + encode(redirectUri)
                + "&response_type=code"
                + "&scope=" + encode(OAUTH_SCOPE)
                + "&state=" + encode(state);
    }

    public String exchangeCode(String code, String redirectUri) {
        String clientId = settings.get(KEY_CLIENT_ID);
        String clientSecret = settings.get(KEY_CLIENT_SECRET);
        if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()) {
            throw new IllegalStateException("请先填写并保存 Gitee Client ID 和 Client Secret");
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("redirect_uri", redirectUri);
        JsonNode token = postToken(form);
        saveToken(token);
        return fetchLogin();
    }

    public String loginWithToken(String token) {
        String value = token == null ? "" : token.trim();
        if (value.isBlank()) {
            throw new IllegalStateException("请输入 Gitee 私人令牌");
        }
        JsonNode user;
        try {
            user = getJson("/user", value);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            if (status == 401 || status == 403) {
                throw new IllegalStateException("令牌无效或已过期，请检查 Gitee 私人令牌");
            }
            throw new IllegalStateException("验证令牌失败：" + friendlyError(e));
        } catch (Exception e) {
            String message = e.getMessage();
            throw new IllegalStateException("验证令牌失败：" + (message == null || message.isBlank() ? "网络错误" : message));
        }
        String login = user.path("login").asText("");
        settings.put(KEY_ACCESS_TOKEN, value);
        settings.put(KEY_REFRESH_TOKEN, "");
        settings.put(KEY_EXPIRES_AT, "0");
        settings.put(KEY_LOGIN, login);
        return login;
    }

    public SyncTask startSync() {
        return startSync("MANUAL");
    }

    public SyncTask startSync(String trigger) {
        synchronized (this) {
            if (syncTaskMapper.countRunning() > 0) {
                throw new IllegalStateException("已有同步任务正在运行，请稍后再试");
            }
            GiteeConfig config = loadConfig();
            String repo = config.getRepo() == null ? "" : config.getRepo().trim();
            String branch = orDefault(config.getBranch(), DEFAULT_BRANCH);
            String dir = normalizeDir(config.getPath());
            if (!repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) {
                throw new IllegalStateException("仓库格式应为 owner/repo，例如 ddlwwc/roamcattery-blog");
            }
            String token = accessToken();
            SyncTask task = new SyncTask(UUID.randomUUID().toString().substring(0, 8),
                    repo, branch, dir, trigger, LocalDateTime.now(clock));
            syncTaskMapper.insert(toRow(task));
            pruneHistory();
            taskExecutor.submit(() -> runSync(task, repo, branch, dir, token));
            return task;
        }
    }

    public SyncTask getTask(String id) {
        if (id == null) {
            return null;
        }
        SyncTaskRow row = syncTaskMapper.selectById(id);
        return row == null ? null : fromRow(row);
    }

    public SyncTask latestTask() {
        SyncTaskRow row = syncTaskMapper.selectLatest();
        return row == null ? null : fromRow(row);
    }

    public List<SyncTask> recentTasks() {
        return rowsToTasks(syncTaskMapper.selectRecent(MONITOR_RECENT_TASKS));
    }

    public List<SyncTask> historyTasks() {
        return rowsToTasks(syncTaskMapper.selectRecent(MAX_HISTORY_TASKS));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverInterruptedTasks() {
        syncTaskMapper.failRunning("服务重启导致任务中断", LocalDateTime.now(clock));
    }

    @PreDestroy
    public void shutdown() {
        taskExecutor.shutdownNow();
    }

    private void runSync(SyncTask task, String repo, String branch, String dir, String token) {
        try {
            JsonNode tree = getJson("/repos/" + repo + "/git/trees/" + encode(branch) + "?recursive=1", token);
            JsonNode nodes = tree.path("tree");
            if (!nodes.isArray()) {
                finishTask(task, "FAILED", "Gitee 返回的目录数据格式异常");
                return;
            }
            if (!dir.isEmpty() && !hasDirectory(nodes, dir)) {
                finishTask(task, "FAILED", "仓库中不存在目录：" + dir + "（可把“Markdown 所在目录”留空，同步整个仓库）");
                return;
            }
            List<String> filePaths = new ArrayList<>();
            for (JsonNode node : nodes) {
                if (!"blob".equals(node.path("type").asText())) {
                    continue;
                }
                String filePath = node.path("path").asText();
                if (isSyncable(filePath, dir)) {
                    filePaths.add(filePath);
                }
            }
            task.setTotal(filePaths.size());
            persist(task);
            if (filePaths.isEmpty()) {
                finishTask(task, "SUCCESS", "未发现可同步的 .md/.markdown/.txt 文件，请检查仓库、分支和目录配置");
                return;
            }
            ExecutorService pool = Executors.newFixedThreadPool(syncThreads,
                    runnable -> daemonThread(runnable, "gitee-sync-worker"));
            try {
                List<Future<?>> futures = new ArrayList<>();
                for (String filePath : filePaths) {
                    futures.add(pool.submit(() -> processFile(task, repo, branch, filePath, token)));
                }
                for (Future<?> future : futures) {
                    try {
                        future.get();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    } catch (ExecutionException ignored) {
                        // processFile 已捕获异常并写入任务错误列表
                    }
                }
            } finally {
                pool.shutdownNow();
            }
            if (task.isRunning()) {
                if (task.getFailed() > 0) {
                    finishTask(task, "PARTIAL_FAILED", "同步完成，部分文件失败");
                } else {
                    finishTask(task, "SUCCESS", "同步完成");
                }
            }
        } catch (Exception e) {
            if (task.isRunning()) {
                finishTask(task, "FAILED", "同步失败：" + friendlyError(e));
            }
        }
    }

    private void processFile(SyncTask task, String repo, String branch, String filePath, String token) {
        try {
            String sourcePath = repo + "/" + filePath;
            Post existing = postService.findBySourcePathIncludingDeleted(sourcePath);
            if (existing != null && existing.isDeleted()) {
                return;
            }
            String markdown = fetchFile(repo, branch, filePath, token);
            String title = ArticleText.titleFromMarkdown(markdown, ArticleText.baseName(fileName(filePath)));
            String summary = ArticleText.excerpt(markdown, 140);
            String dirPath = directoryOf(filePath);
            if (existing == null) {
                directoryService.ensureDirectories(dirPath);
                Post post = new Post();
                post.setTitle(title);
                post.setSummary(summary);
                post.setContentMd(markdown);
                post.setKind("MARKDOWN");
                post.setSourcePath(sourcePath);
                post.setDirPath(dirPath);
                post.setDraft(false);
                post.setPublishedAt(LocalDateTime.now());
                postService.save(post);
                task.incrementCreated();
            } else {
                existing.setTitle(title);
                existing.setSummary(summary);
                existing.setContentMd(markdown);
                postService.save(existing);
                task.incrementUpdated();
            }
        } catch (Exception e) {
            task.addError(filePath + "：" + friendlyError(e));
        } finally {
            task.incrementProcessed();
            persist(task);
        }
    }

    private void finishTask(SyncTask task, String status, String message) {
        synchronized (task) {
            task.finish(status, message, LocalDateTime.now(clock));
            persistLocked(task);
        }
    }

    private void persist(SyncTask task) {
        synchronized (task) {
            persistLocked(task);
        }
    }

    private void persistLocked(SyncTask task) {
        syncTaskMapper.updateById(toRow(task));
    }

    private List<SyncTask> rowsToTasks(List<SyncTaskRow> rows) {
        List<SyncTask> result = new ArrayList<>();
        for (SyncTaskRow row : rows) {
            result.add(fromRow(row));
        }
        return result;
    }

    private static SyncTaskRow toRow(SyncTask task) {
        SyncTaskRow row = new SyncTaskRow();
        row.setId(task.getId());
        row.setRepo(task.getRepo());
        row.setBranch(task.getBranch());
        row.setRepoPath(task.getPath());
        row.setTriggerType(task.getTrigger());
        row.setStatus(task.getStatus());
        row.setTotal(task.getTotal());
        row.setProcessed(task.getProcessed());
        row.setCreatedCount(task.getCreated());
        row.setUpdatedCount(task.getUpdated());
        row.setFailedCount(task.getFailed());
        row.setErrors(String.join("\n", task.getErrors()));
        row.setErrorsTruncated(task.isErrorsTruncated());
        String message = task.getMessage() == null ? "" : task.getMessage();
        row.setMessage(message.length() > 500 ? message.substring(0, 500) : message);
        row.setStartedAt(task.getStartedAt());
        row.setFinishedAt(task.getFinishedAt());
        return row;
    }

    private static SyncTask fromRow(SyncTaskRow row) {
        List<String> errors = row.getErrors() == null || row.getErrors().isEmpty()
                ? List.of()
                : Arrays.stream(row.getErrors().split("\n")).filter(value -> !value.isEmpty()).toList();
        return new SyncTask(row.getId(), row.getRepo(), row.getBranch(), row.getRepoPath(), row.getTriggerType(),
                row.getStatus(), value(row.getTotal()), value(row.getProcessed()),
                value(row.getCreatedCount()), value(row.getUpdatedCount()), value(row.getFailedCount()),
                errors, Boolean.TRUE.equals(row.getErrorsTruncated()), row.getMessage(),
                row.getStartedAt(), row.getFinishedAt());
    }

    private static int value(Integer value) {
        return value == null ? 0 : value;
    }

    private void pruneHistory() {
        List<SyncTaskRow> rows = syncTaskMapper.selectList(new LambdaQueryWrapper<SyncTaskRow>()
                .orderByDesc(SyncTaskRow::getStartedAt)
                .orderByDesc(SyncTaskRow::getSeq));
        int kept = 0;
        for (SyncTaskRow row : rows) {
            if (kept < MAX_HISTORY_TASKS) {
                kept++;
                continue;
            }
            if (!"RUNNING".equals(row.getStatus())) {
                syncTaskMapper.deleteById(row.getId());
            }
        }
    }

    private String accessToken() {
        String token = settings.get(KEY_ACCESS_TOKEN);
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("请先点击“保存并授权 Gitee”完成授权");
        }
        long expiresAt = parseLong(settings.get(KEY_EXPIRES_AT), 0L);
        if (expiresAt > 0 && expiresAt - System.currentTimeMillis() < 5 * 60_000L) {
            return refreshAccessToken();
        }
        return token;
    }

    private String refreshAccessToken() {
        String refreshToken = settings.get(KEY_REFRESH_TOKEN);
        String clientId = settings.get(KEY_CLIENT_ID);
        String clientSecret = settings.get(KEY_CLIENT_SECRET);
        if (refreshToken == null || refreshToken.isBlank()
                || clientId == null || clientId.isBlank()
                || clientSecret == null || clientSecret.isBlank()) {
            throw new IllegalStateException("Gitee 授权已过期，请重新点击“保存并授权 Gitee”");
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        JsonNode token;
        try {
            token = postToken(form);
        } catch (Exception e) {
            throw new IllegalStateException("Gitee 授权已过期或已失效，请重新点击“保存并授权 Gitee”");
        }
        saveToken(token);
        return token.path("access_token").asText();
    }

    private JsonNode postToken(MultiValueMap<String, String> form) {
        JsonNode node;
        try {
            String body = oauthClient.post()
                    .uri(OAUTH_TOKEN_URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
            node = objectMapper.readTree(body == null ? "{}" : body);
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("Gitee 授权失败：" + friendlyError(e));
        } catch (Exception e) {
            String message = e.getMessage();
            throw new IllegalStateException("Gitee 授权失败：" + (message == null || message.isBlank() ? "网络错误" : message));
        }
        if (node.path("access_token").asText().isBlank()) {
            throw new IllegalStateException("Gitee 授权失败：未返回 access_token");
        }
        return node;
    }

    private void saveToken(JsonNode token) {
        settings.put(KEY_ACCESS_TOKEN, token.path("access_token").asText());
        String refresh = token.path("refresh_token").asText("");
        if (!refresh.isBlank()) {
            settings.put(KEY_REFRESH_TOKEN, refresh);
        }
        long expiresIn = token.path("expires_in").asLong(86400L);
        settings.put(KEY_EXPIRES_AT, String.valueOf(System.currentTimeMillis() + expiresIn * 1000L));
    }

    private String fetchLogin() {
        try {
            JsonNode user = getJson("/user", settings.get(KEY_ACCESS_TOKEN));
            String login = user.path("login").asText("");
            settings.put(KEY_LOGIN, login);
            return login;
        } catch (Exception e) {
            return "";
        }
    }

    private boolean isSyncable(String filePath, String dir) {
        String lower = filePath.toLowerCase(Locale.ROOT);
        if (!(lower.endsWith(".md") || lower.endsWith(".markdown") || lower.endsWith(".txt"))) {
            return false;
        }
        for (String segment : filePath.split("/")) {
            if (segment.startsWith(".")) {
                return false;
            }
        }
        return dir.isEmpty() || filePath.startsWith(dir + "/");
    }

    private static boolean hasDirectory(JsonNode nodes, String dir) {
        String prefix = dir + "/";
        for (JsonNode node : nodes) {
            String path = node.path("path").asText();
            if (path.equals(dir) || path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private String fetchFile(String repo, String branch, String filePath, String token) throws Exception {
        JsonNode node = getJson("/repos/" + repo + "/contents/" + encodePath(filePath)
                + "?ref=" + encode(branch), token);
        if (!"base64".equals(node.path("encoding").asText())) {
            throw new IllegalStateException("文件内容格式不受支持");
        }
        byte[] decoded = Base64.getMimeDecoder().decode(node.path("content").asText());
        String text = stripBom(new String(decoded, StandardCharsets.UTF_8)).strip();
        if (text.isEmpty()) {
            throw new IllegalStateException("文件内容为空");
        }
        return text;
    }

    private JsonNode getJson(String path, String token) throws Exception {
        RestClient.RequestHeadersSpec<?> spec = restClient.get()
                .uri(URI.create(apiBase + path));
        if (token != null && !token.isBlank()) {
            spec = spec.header("Authorization", "token " + token);
        }
        String body = spec.retrieve().body(String.class);
        return objectMapper.readTree(body == null ? "{}" : body);
    }

    private static String friendlyError(Exception e) {
        if (e instanceof RestClientResponseException response) {
            int status = response.getStatusCode().value();
            if (status == 401) {
                return "Gitee 授权或令牌已失效，请重新授权 Gitee 登录或更新令牌";
            }
            if (status == 403) {
                return "访问被拒绝（请检查 Gitee 授权范围、仓库地址或权限）";
            }
            if (status == 404) {
                return "仓库或分支不存在（404）";
            }
            return "Gitee API 返回 HTTP " + status;
        }
        String message = e.getMessage();
        return message == null || message.isBlank() ? "请求失败" : message;
    }

    private static String directoryOf(String filePath) {
        int slash = filePath.lastIndexOf('/');
        return slash > 0 ? filePath.substring(0, slash) : "";
    }

    private static long parseLong(String value, long fallback) {
        try {
            return value == null || value.isBlank() ? fallback : Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String normalizeDir(String path) {
        if (path == null) {
            return "";
        }
        String value = path.trim().replace('\\', '/');
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String encodePath(String path) {
        return Arrays.stream(path.split("/"))
                .map(GiteeSyncService::encode)
                .collect(Collectors.joining("/"));
    }

    private static String fileName(String path) {
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private static String stripBom(String text) {
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    private static Thread daemonThread(Runnable runnable, String name) {
        Thread thread = new Thread(runnable, name);
        thread.setDaemon(true);
        return thread;
    }
}
