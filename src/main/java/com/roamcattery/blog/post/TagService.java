package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

@Service
public class TagService {

    private static final int MAX_NAME_LENGTH = 30;

    private final TagMapper tagMapper;
    private final PostTagMapper postTagMapper;

    public TagService(TagMapper tagMapper, PostTagMapper postTagMapper) {
        this.tagMapper = tagMapper;
        this.postTagMapper = postTagMapper;
    }

    public List<String> parseNames(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        Map<String, String> unique = new LinkedHashMap<>();
        for (String part : raw.split("[,，]")) {
            String name = normalizeName(part);
            if (!name.isEmpty()) {
                unique.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
            }
        }
        return new ArrayList<>(unique.values());
    }

    public String normalizeName(String raw) {
        if (raw == null) {
            return "";
        }
        String name = raw.strip().replaceAll("(?U)\\s+", " ");
        if (name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("标签名不能超过 30 个字符：" + name);
        }
        return name;
    }

    public Tag findByName(String rawName) {
        String name = normalizeName(rawName);
        if (name.isEmpty()) {
            return null;
        }
        return tagMapper.selectOne(new LambdaQueryWrapper<Tag>().eq(Tag::getName, name).last("LIMIT 1"));
    }

    public Tag resolveOrCreate(String rawName) {
        String name = normalizeName(rawName);
        if (name.isEmpty()) {
            throw new IllegalArgumentException("标签名不能为空");
        }
        Tag existing = findByName(name);
        if (existing != null) {
            return existing;
        }
        Tag tag = new Tag();
        tag.setName(name);
        try {
            tagMapper.insert(tag);
            return tag;
        } catch (DuplicateKeyException e) {
            Tag raced = findByName(name);
            if (raced != null) {
                return raced;
            }
            throw new IllegalArgumentException("标签已存在：" + name);
        }
    }

    public List<Tag> findAll() {
        return tagMapper.selectList(new LambdaQueryWrapper<Tag>().orderByAsc(Tag::getName));
    }

    public List<TagCountRow> publishedCounts() {
        return tagMapper.selectPublishedCounts();
    }

    public List<TagCountRow> adminCounts() {
        return tagMapper.selectAllCounts();
    }

    public String publishedSignature() {
        return tagMapper.selectPublishedSignature();
    }

    public void assignTags(long postId, List<String> names) {
        postTagMapper.deleteByPostId(postId);
        Set<Long> seen = new LinkedHashSet<>();
        for (String raw : names) {
            String name = normalizeName(raw);
            if (name.isEmpty()) {
                continue;
            }
            Tag tag = resolveOrCreate(name);
            if (seen.add(tag.getId())) {
                postTagMapper.insertIgnore(postId, tag.getId());
            }
        }
    }

    public List<Tag> tagsOfPost(long postId) {
        return tagsForPosts(List.of(postId)).getOrDefault(postId, List.of());
    }

    public Map<Long, List<Tag>> tagsForPosts(Collection<Long> postIds) {
        Map<Long, List<Tag>> result = new LinkedHashMap<>();
        if (postIds == null || postIds.isEmpty()) {
            return result;
        }
        Set<Long> ids = new LinkedHashSet<>(postIds);
        for (Long id : ids) {
            if (id != null) {
                result.put(id, new ArrayList<>());
            }
        }
        if (result.isEmpty()) {
            return result;
        }
        for (PostTagRow row : postTagMapper.selectRowsByPostIds(ids)) {
            List<Tag> list = result.get(row.getPostId());
            if (list != null) {
                Tag tag = new Tag();
                tag.setId(row.getTagId());
                tag.setName(row.getTagName());
                list.add(tag);
            }
        }
        return result;
    }

    public void fillTags(List<Post> posts) {
        if (posts == null || posts.isEmpty()) {
            return;
        }
        List<Long> ids = new ArrayList<>();
        for (Post post : posts) {
            if (post != null && post.getId() != null) {
                ids.add(post.getId());
            }
        }
        Map<Long, List<Tag>> map = tagsForPosts(ids);
        for (Post post : posts) {
            if (post != null && post.getId() != null) {
                post.setTags(map.getOrDefault(post.getId(), new ArrayList<>()));
            }
        }
    }

    public int addTags(Collection<Long> postIds, String rawNames) {
        List<String> names = parseNames(rawNames);
        if (names.isEmpty()) {
            throw new IllegalArgumentException("请输入标签名");
        }
        if (postIds == null || postIds.isEmpty()) {
            throw new IllegalArgumentException("请先选择文章");
        }
        List<Long> tagIds = new ArrayList<>();
        for (String name : names) {
            tagIds.add(resolveOrCreate(name).getId());
        }
        int changed = 0;
        for (Long postId : new LinkedHashSet<>(postIds)) {
            for (Long tagId : tagIds) {
                changed += postTagMapper.insertIgnore(postId, tagId);
            }
        }
        return changed;
    }

    public int removeTags(Collection<Long> postIds, String rawNames) {
        List<String> names = parseNames(rawNames);
        if (names.isEmpty()) {
            throw new IllegalArgumentException("请输入要移除的标签名");
        }
        if (postIds == null || postIds.isEmpty()) {
            throw new IllegalArgumentException("请先选择文章");
        }
        List<Long> tagIds = new ArrayList<>();
        for (String name : names) {
            Tag tag = findByName(name);
            if (tag != null) {
                tagIds.add(tag.getId());
            }
        }
        if (tagIds.isEmpty()) {
            return 0;
        }
        return postTagMapper.deleteBatch(new LinkedHashSet<>(postIds), tagIds);
    }

    public Tag renameTag(long id, String rawName) {
        Tag tag = tagMapper.selectById(id);
        if (tag == null) {
            throw new IllegalArgumentException("标签不存在");
        }
        String name = normalizeName(rawName);
        if (name.isEmpty()) {
            throw new IllegalArgumentException("标签名不能为空");
        }
        Tag existing = findByName(name);
        if (existing != null && !existing.getId().equals(id)) {
            throw new IllegalArgumentException("标签已存在：" + name);
        }
        tag.setName(name);
        tagMapper.updateById(tag);
        return tag;
    }

    public void deleteTag(long id) {
        Tag tag = tagMapper.selectById(id);
        if (tag == null) {
            throw new IllegalArgumentException("标签不存在");
        }
        postTagMapper.deleteByTagId(id);
        tagMapper.deleteById(id);
    }
}
