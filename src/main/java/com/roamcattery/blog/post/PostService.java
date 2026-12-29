package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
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

    public IPage<Post> pagePublished(long current, int size, String dir) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<Post>()
                .eq(Post::isDraft, false)
                .isNull(Post::getDeletedAt);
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
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public IPage<Post> searchPublished(String keyword, long current, int size) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<Post>()
                .eq(Post::isDraft, false)
                .isNull(Post::getDeletedAt);
        applySearch(query, keyword);
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public IPage<Post> searchAll(String keyword, long current, int size) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<>();
        query.isNull(Post::getDeletedAt);
        applySearch(query, keyword);
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public IPage<Post> pageAdmin(long current, int size, String dir, boolean filterDir, String keyword) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<>();
        query.isNull(Post::getDeletedAt);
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

    public Post get(long id) {
        Post post = postMapper.selectById(id);
        return post == null || post.isDeleted() ? null : post;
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
        List<Post> rows = postMapper.selectList(new QueryWrapper<Post>()
                .select("dir_path")
                .eq("draft", false)
                .isNull("deleted_at")
                .ne("dir_path", ""));
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Post row : rows) {
            if (row.getDirPath() != null && !row.getDirPath().isBlank()) {
                counts.merge(row.getDirPath(), 1, Integer::sum);
            }
        }
        return counts;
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
        List<Post> candidates = postMapper.selectList(new LambdaQueryWrapper<Post>()
                .select(Post::getId, Post::getTitle, Post::getSummary, Post::getKind,
                        Post::getDirPath, Post::getPublishedAt)
                .eq(Post::isDraft, false)
                .isNull(Post::getDeletedAt)
                .ne(Post::getId, current.getId()));
        if (candidates.isEmpty()) {
            return List.of();
        }
        Set<Long> currentTagIds = new HashSet<>();
        for (PostTagRow row : postTagMapper.selectRowsByPostIds(List.of(current.getId()))) {
            currentTagIds.add(row.getTagId());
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
        String currentDir = current.getDirPath() == null ? "" : current.getDirPath();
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
        if (post.getId() == null) {
            postMapper.insert(post);
        } else {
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
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public List<Post> trashedPosts() {
        return postMapper.selectList(new LambdaQueryWrapper<Post>()
                .select(Post::getId, Post::getTitle, Post::getKind, Post::getFilePath)
                .isNotNull(Post::getDeletedAt));
    }

    public long count() {
        return postMapper.selectCount(null);
    }

    private static void orderLatestFirst(LambdaQueryWrapper<Post> query) {
        query.orderByDesc(Post::getPublishedAt).orderByDesc(Post::getId);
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
