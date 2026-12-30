package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.roamcattery.blog.render.MarkdownText;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class PostService {

    private final PostMapper postMapper;
    private final PostTagMapper postTagMapper;

    public PostService(PostMapper postMapper, PostTagMapper postTagMapper) {
        this.postMapper = postMapper;
        this.postTagMapper = postTagMapper;
    }

    public record Adjacent(Post prev, Post next) {
    }

    public record RestoreOutcome(boolean scheduledExpired) {
    }

    public record AdminStatusCounts(long all, long published, long draft, long scheduled) {
    }

    public record BatchResult(int affected, int ignored) {
    }

    public IPage<Post> pagePublished(long current, int size, String dir) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<Post>()
                .eq(Post::isDraft, false)
                .isNull(Post::getDeletedAt);
        selectListColumns(query);
        if (dir != null && !dir.isBlank()) {
            query.and(wrapper -> wrapper.eq(Post::getDirPath, dir)
                    .or()
                    .likeRight(Post::getDirPath, dir + "/"));
        }
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public IPage<Post> pagePublishedByTag(long tagId, long current, int size) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<Post>()
                .eq(Post::isDraft, false)
                .isNull(Post::getDeletedAt)
                .inSql(Post::getId, "SELECT post_id FROM post_tag WHERE tag_id = " + tagId);
        selectListColumns(query);
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public long countPublishedByTag(long tagId) {
        return postMapper.selectCount(new LambdaQueryWrapper<Post>()
                .eq(Post::isDraft, false)
                .isNull(Post::getDeletedAt)
                .inSql(Post::getId, "SELECT post_id FROM post_tag WHERE tag_id = " + tagId));
    }

    public IPage<Post> pageAll(long current, int size) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<>();
        query.isNull(Post::getDeletedAt);
        selectAdminColumns(query);
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public IPage<Post> searchPublished(String keyword, long current, int size) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<Post>()
                .eq(Post::isDraft, false)
                .isNull(Post::getDeletedAt);
        selectListColumns(query);
        applySearch(query, keyword);
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public IPage<Post> searchAll(String keyword, long current, int size) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<>();
        query.isNull(Post::getDeletedAt);
        selectAdminColumns(query);
        applySearch(query, keyword);
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public IPage<Post> pageAdmin(long current, int size, String dir, boolean filterDir, String keyword) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<>();
        query.isNull(Post::getDeletedAt);
        selectAdminColumns(query);
        if (filterDir) {
            String value = dir == null ? "" : dir;
            if (value.isBlank()) {
                query.eq(Post::getDirPath, "");
            } else {
                query.and(wrapper -> wrapper.eq(Post::getDirPath, value)
                        .or()
                        .likeRight(Post::getDirPath, value + "/"));
            }
        }
        applySearch(query, keyword);
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public IPage<Post> pageAdmin(long current, int size, String keyword, PostStatusFilter filter) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<>();
        query.isNull(Post::getDeletedAt);
        selectAdminColumns(query);
        applyStatusFilter(query, filter);
        applySearch(query, keyword);
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public AdminStatusCounts adminStatusCounts() {
        java.util.Map<String, Object> row = postMapper.selectAdminStatusCounts();
        return new AdminStatusCounts(
                toLong(row.get("all_count")),
                toLong(row.get("published_count")),
                toLong(row.get("draft_count")),
                toLong(row.get("scheduled_count")));
    }

    private static long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    public long countDrafts() {
        return postMapper.selectCount(new LambdaQueryWrapper<Post>()
                .isNull(Post::getDeletedAt).eq(Post::isDraft, true).isNull(Post::getScheduledAt));
    }

    public long countScheduled() {
        return postMapper.selectCount(new LambdaQueryWrapper<Post>()
                .isNull(Post::getDeletedAt).eq(Post::isDraft, true).isNotNull(Post::getScheduledAt));
    }

    public List<Post> recentlyUpdated(int limit) {
        return postMapper.selectList(new LambdaQueryWrapper<Post>()
                .select(Post::getId, Post::getTitle, Post::getSummary, Post::getKind, Post::getDirPath,
                        Post::isDraft, Post::getScheduledAt, Post::getPublishedAt, Post::getUpdatedAt)
                .isNull(Post::getDeletedAt)
                .orderByDesc(Post::getUpdatedAt)
                .orderByDesc(Post::getId)
                .last("LIMIT " + Math.max(0, limit)));
    }

    public Post get(long id) {
        Post post = postMapper.selectById(id);
        if (post == null || post.isDeleted()) {
            return null;
        }
        if (post.getWordCount() == 0 && post.getContentText() != null && !post.getContentText().isEmpty()) {
            post.setWordCount(Post.countWords(post.getContentText()));
        }
        return post;
    }

    public Post getTrashed(long id) {
        Post post = postMapper.selectById(id);
        return post == null || !post.isDeleted() ? null : post;
    }

    public Post findBySourcePath(String sourcePath) {
        return postMapper.selectOne(new LambdaQueryWrapper<Post>()
                .eq(Post::getSourcePath, sourcePath)
                .isNull(Post::getDeletedAt));
    }

    public Post findBySourcePathIncludingDeleted(String sourcePath) {
        return postMapper.selectOne(new LambdaQueryWrapper<Post>()
                .eq(Post::getSourcePath, sourcePath));
    }

    public Map<String, Integer> publishedDirCounts() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (DirCountRow row : postMapper.selectPublishedDirCounts()) {
            if (row.getDirPath() != null && !row.getDirPath().isBlank()
                    && row.getPostCount() != null && row.getPostCount() > 0) {
                counts.put(row.getDirPath(), row.getPostCount());
            }
        }
        return counts;
    }

    public String publishedSignature() {
        return postMapper.selectPublishedSignature();
    }

    public long countPublished() {
        return postMapper.selectCount(new LambdaQueryWrapper<Post>()
                .eq(Post::isDraft, false)
                .isNull(Post::getDeletedAt));
    }

    public List<Post> latestPublished(int limit) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<Post>()
                .eq(Post::isDraft, false)
                .isNull(Post::getDeletedAt);
        orderLatestFirst(query);
        query.last("LIMIT " + Math.max(0, limit));
        return postMapper.selectList(query);
    }

    public List<Post> publishedPostsForListing() {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<Post>()
                .select(Post::getId, Post::getTitle, Post::getSummary, Post::getKind,
                        Post::getDirPath, Post::getPublishedAt, Post::getUpdatedAt)
                .eq(Post::isDraft, false)
                .isNull(Post::getDeletedAt);
        orderLatestFirst(query);
        return postMapper.selectList(query);
    }

    public Adjacent adjacentPublished(Post current) {
        if (current == null || current.getId() == null || current.getPublishedAt() == null) {
            return new Adjacent(null, null);
        }
        return new Adjacent(neighbor(current, true), neighbor(current, false));
    }

    private Post neighbor(Post current, boolean older) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<Post>()
                .select(Post::getId, Post::getTitle, Post::getSummary, Post::getKind,
                        Post::getDirPath, Post::getPublishedAt)
                .eq(Post::isDraft, false)
                .isNull(Post::getDeletedAt);
        if (older) {
            query.and(w -> w.lt(Post::getPublishedAt, current.getPublishedAt())
                    .or(inner -> inner.eq(Post::getPublishedAt, current.getPublishedAt())
                            .lt(Post::getId, current.getId())))
                    .orderByDesc(Post::getPublishedAt)
                    .orderByDesc(Post::getId);
        } else {
            query.and(w -> w.gt(Post::getPublishedAt, current.getPublishedAt())
                    .or(inner -> inner.eq(Post::getPublishedAt, current.getPublishedAt())
                            .gt(Post::getId, current.getId())))
                    .orderByAsc(Post::getPublishedAt)
                    .orderByAsc(Post::getId);
        }
        List<Post> rows = postMapper.selectList(query.last("LIMIT 1"));
        return rows.stream().findFirst().orElse(null);
    }

    public List<Post> relatedPublished(Post current) {
        if (current == null || current.getId() == null) {
            return List.of();
        }
        Set<Long> currentTagIds = new HashSet<>();
        for (PostTagRow row : postTagMapper.selectRowsByPostIds(List.of(current.getId()))) {
            currentTagIds.add(row.getTagId());
        }
        String currentDir = current.getDirPath() == null ? "" : current.getDirPath();
        List<Post> candidates = postMapper.selectRelatedCandidates(current.getId(), currentDir,
                new ArrayList<>(currentTagIds));
        if (candidates.isEmpty()) {
            return List.of();
        }
        Map<Long, Integer> sharedTags = new HashMap<>();
        if (!currentTagIds.isEmpty()) {
            List<Long> candidateIds = new ArrayList<>();
            for (Post candidate : candidates) {
                candidateIds.add(candidate.getId());
            }
            for (PostTagRow row : postTagMapper.selectRowsByPostIds(candidateIds)) {
                if (currentTagIds.contains(row.getTagId())) {
                    sharedTags.merge(row.getPostId(), 1, Integer::sum);
                }
            }
        }
        Map<Long, Integer> scores = new HashMap<>();
        for (Post candidate : candidates) {
            int score = sharedTags.getOrDefault(candidate.getId(), 0);
            if (!currentDir.isBlank() && currentDir.equals(candidate.getDirPath())) {
                score += 2;
            }
            if (score > 0) {
                scores.put(candidate.getId(), score);
            }
        }
        return candidates.stream()
                .filter(candidate -> scores.containsKey(candidate.getId()))
                .sorted(Comparator
                        .comparingInt((Post post) -> scores.get(post.getId())).reversed()
                        .thenComparing(Post::getPublishedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Post::getId, Comparator.reverseOrder()))
                .limit(3)
                .toList();
    }

    public Post save(Post post) {
        if (post.getKind() == null || post.getKind().isBlank()) {
            post.setKind("MARKDOWN");
        }
        if (post.getDirPath() == null) {
            post.setDirPath("");
        }
        if (post.getPublishedAt() == null) {
            post.setPublishedAt(LocalDateTime.now());
        }
        post.setContentText(MarkdownText.toPlainText(post.getContentMd()));
        post.setWordCount(Post.countWords(post.getContentText()));
        if (post.getId() == null) {
            postMapper.insert(post);
        } else {
            // 让数据库 ON UPDATE 刷新 updated_at，避免旧时间写回导致 feed/sitemap 版本不更新
            post.setUpdatedAt(null);
            post.setCreatedAt(null);
            postMapper.updateById(post);
        }
        return post;
    }

    public void delete(long id) {
        postMapper.deleteById(id);
    }

    public boolean softDelete(long id, LocalDateTime now) {
        return postMapper.softDelete(id, now) > 0;
    }

    public BatchResult batchPublish(List<Long> ids, LocalDateTime now) {
        LocalDateTime value = now.withSecond(0).withNano(0);
        int affected = 0;
        int ignored = 0;
        for (Long id : new java.util.LinkedHashSet<>(ids == null ? List.<Long>of() : ids)) {
            if (id == null) {
                continue;
            }
            if (postMapper.batchPublish(id, value) > 0) {
                affected++;
            } else {
                ignored++;
            }
        }
        return new BatchResult(affected, ignored);
    }

    public BatchResult batchDraft(List<Long> ids) {
        int affected = 0;
        int ignored = 0;
        for (Long id : new java.util.LinkedHashSet<>(ids == null ? List.<Long>of() : ids)) {
            if (id == null) {
                continue;
            }
            if (postMapper.batchDraft(id) > 0) {
                affected++;
            } else {
                ignored++;
            }
        }
        return new BatchResult(affected, ignored);
    }

    public BatchResult batchSoftDelete(List<Long> ids, LocalDateTime now) {
        int affected = 0;
        int ignored = 0;
        for (Long id : new java.util.LinkedHashSet<>(ids)) {
            if (id == null) {
                continue;
            }
            if (get(id) == null) {
                ignored++;
                continue;
            }
            if (softDelete(id, now)) {
                affected++;
            } else {
                ignored++;
            }
        }
        return new BatchResult(affected, ignored);
    }

    public RestoreOutcome restore(long id, LocalDateTime now) {
        Post post = getTrashed(id);
        if (post == null) {
            return null;
        }
        boolean scheduledExpired = post.isScheduled()
                && post.getScheduledAt() != null
                && !post.getScheduledAt().isAfter(now);
        LocalDateTime restoredSchedule = scheduledExpired ? null : post.getScheduledAt();
        int updated = postMapper.restore(id, post.isDraft(), restoredSchedule);
        return updated > 0 ? new RestoreOutcome(scheduledExpired) : null;
    }

    public IPage<Post> pageTrash(long current, int size) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<Post>()
                .isNotNull(Post::getDeletedAt)
                .orderByDesc(Post::getDeletedAt)
                .orderByDesc(Post::getId);
        selectAdminColumns(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public List<Post> trashedPosts() {
        return postMapper.selectList(new LambdaQueryWrapper<Post>()
                .select(Post::getId, Post::getTitle, Post::getKind, Post::getFilePath)
                .isNotNull(Post::getDeletedAt));
    }

    public List<String> allMarkdownContents() {
        return postMapper.selectList(new LambdaQueryWrapper<Post>()
                        .select(Post::getId, Post::getContentMd)
                        .like(Post::getContentMd, "/media/"))
                .stream()
                .map(Post::getContentMd)
                .filter(value -> value != null && !value.isEmpty())
                .toList();
    }

    public long count() {
        return postMapper.selectCount(null);
    }

    private static void orderLatestFirst(LambdaQueryWrapper<Post> query) {
        query.orderByDesc(Post::getPublishedAt).orderByDesc(Post::getId);
    }

    private static void selectListColumns(LambdaQueryWrapper<Post> query) {
        query.select(Post::getId, Post::getTitle, Post::getSummary, Post::getWordCount,
                Post::getKind, Post::getFilePath, Post::getSourcePath, Post::getDirPath,
                Post::isDraft, Post::getPublishedAt, Post::getScheduledAt, Post::getDeletedAt,
                Post::getCreatedAt, Post::getUpdatedAt);
    }

    private static void selectAdminColumns(LambdaQueryWrapper<Post> query) {
        query.select(Post::getId, Post::getTitle, Post::getSummary, Post::getWordCount,
                Post::getKind, Post::getFilePath, Post::getSourcePath, Post::getDirPath,
                Post::isDraft, Post::getPublishedAt, Post::getScheduledAt, Post::getDeletedAt,
                Post::getCreatedAt, Post::getUpdatedAt);
    }

    private static void applyStatusFilter(LambdaQueryWrapper<Post> query, PostStatusFilter filter) {
        PostStatusFilter resolved = filter == null ? PostStatusFilter.ALL : filter;
        switch (resolved) {
            case PUBLISHED -> query.eq(Post::isDraft, false);
            case DRAFT -> query.eq(Post::isDraft, true).isNull(Post::getScheduledAt);
            case SCHEDULED -> query.eq(Post::isDraft, true).isNotNull(Post::getScheduledAt);
            default -> {
            }
        }
    }

    private static void applySearch(LambdaQueryWrapper<Post> query, String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return;
        }
        for (String term : keyword.strip().split("(?U)\\s+")) {
            if (term.isBlank()) {
                continue;
            }
            query.and(wrapper -> wrapper
                    .apply("INSTR(LOWER(COALESCE(title, '')), LOWER({0})) > 0", term)
                    .or()
                    .apply("INSTR(LOWER(COALESCE(summary, '')), LOWER({0})) > 0", term)
                    .or()
                    .apply("INSTR(LOWER(COALESCE(content_text, '')), LOWER({0})) > 0", term)
                    .or()
                    .apply("EXISTS (SELECT 1 FROM post_tag pt JOIN tag t ON t.id = pt.tag_id "
                            + "WHERE pt.post_id = post.id AND INSTR(LOWER(t.name), LOWER({0})) > 0)", term));
        }
    }
}
