package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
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
        query.orderByDesc(Post::getPublishedAt).orderByDesc(Post::getId);
        return postMapper.selectPage(new Page<>(current, size), query);
    }

    public IPage<Post> pageAll(long current, int size) {
        return postMapper.selectPage(new Page<>(current, size), new LambdaQueryWrapper<Post>()
                .orderByDesc(Post::getPublishedAt)
                .orderByDesc(Post::getId));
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
}
