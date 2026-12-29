package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.roamcattery.blog.render.MarkdownText;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class PostService {

    private final PostMapper postMapper;

    public PostService(PostMapper postMapper) {
        this.postMapper = postMapper;
    }

    public IPage<Post> pagePublished(long current, int size, String dir) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<Post>()
                .eq(Post::isDraft, false);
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
                .inSql(Post::getId, "SELECT post_id FROM post_tag WHERE tag_id = " + tagId);
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public long countPublishedByTag(long tagId) {
        return postMapper.selectCount(new LambdaQueryWrapper<Post>()
                .eq(Post::isDraft, false)
                .inSql(Post::getId, "SELECT post_id FROM post_tag WHERE tag_id = " + tagId));
    }

    public IPage<Post> pageAll(long current, int size) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<>();
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public IPage<Post> searchPublished(String keyword, long current, int size) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<Post>()
                .eq(Post::isDraft, false);
        applySearch(query, keyword);
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public IPage<Post> searchAll(String keyword, long current, int size) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<>();
        applySearch(query, keyword);
        orderLatestFirst(query);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public IPage<Post> pageAdmin(long current, int size, String dir, boolean filterDir, String keyword) {
        LambdaQueryWrapper<Post> query = new LambdaQueryWrapper<>();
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
        return postMapper.selectById(id);
    }

    public Post findBySourcePath(String sourcePath) {
        return postMapper.selectOne(new LambdaQueryWrapper<Post>().eq(Post::getSourcePath, sourcePath));
    }

    public Map<String, Integer> publishedDirCounts() {
        List<Post> rows = postMapper.selectList(new QueryWrapper<Post>()
                .select("dir_path")
                .eq("draft", false)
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
        return postMapper.selectCount(new LambdaQueryWrapper<Post>().eq(Post::isDraft, false));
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
