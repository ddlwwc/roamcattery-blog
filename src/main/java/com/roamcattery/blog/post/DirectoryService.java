package com.roamcattery.blog.post;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DirectoryService {

    private final DirectoryMapper directoryMapper;
    private final PostMapper postMapper;

    public DirectoryService(DirectoryMapper directoryMapper, PostMapper postMapper) {
        this.directoryMapper = directoryMapper;
        this.postMapper = postMapper;
    }

    public String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.strip().replace('\\', '/').replaceAll("/+", "/");
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        if (value.isEmpty()) {
            return "";
        }
        if (value.length() > 500) {
            throw new IllegalArgumentException("目录路径过长");
        }
        for (String segment : value.split("/")) {
            if (segment.isBlank() || ".".equals(segment) || "..".equals(segment)) {
                throw new IllegalArgumentException("目录路径不合法：" + value);
            }
        }
        return value;
    }

    public String ensureDirectories(String rawPath) {
        String path = normalize(rawPath);
        if (path.isEmpty()) {
            return "";
        }
        String prefix = "";
        for (String segment : path.split("/")) {
            prefix = prefix.isEmpty() ? segment : prefix + "/" + segment;
            directoryMapper.insertIgnore(prefix);
        }
        return path;
    }

    public String create(String rawPath) {
        String path = normalize(rawPath);
        if (path.isEmpty()) {
            throw new IllegalArgumentException("目录路径不能为空");
        }
        if (directoryMapper.countByPath(path) > 0) {
            throw new IllegalArgumentException("目录已存在：" + path);
        }
        ensureDirectories(path);
        return path;
    }

    @Transactional
    public void rename(String rawOldPath, String rawNewPath) {
        String oldPath = normalize(rawOldPath);
        String newPath = normalize(rawNewPath);
        if (oldPath.isEmpty() || newPath.isEmpty()) {
            throw new IllegalArgumentException("目录路径不能为空");
        }
        if (oldPath.equals(newPath)) {
            throw new IllegalArgumentException("新目录路径与原路径相同");
        }
        if (directoryMapper.countByPath(oldPath) == 0) {
            throw new IllegalArgumentException("目录不存在：" + oldPath);
        }
        if (newPath.startsWith(oldPath + "/")) {
            throw new IllegalArgumentException("不能把目录重命名到自身子目录下");
        }
        if (directoryMapper.countByPath(newPath) > 0) {
            throw new IllegalArgumentException("目标目录已存在：" + newPath);
        }
        int slash = newPath.lastIndexOf('/');
        if (slash > 0) {
            ensureDirectories(newPath.substring(0, slash));
        }
        String oldPrefix = oldPath + "/";
        directoryMapper.renameDirectoryPrefix(oldPath, oldPrefix, newPath);
        directoryMapper.renamePostPrefix(oldPath, oldPrefix, newPath);
    }

    public void delete(String rawPath) {
        String path = normalize(rawPath);
        if (path.isEmpty()) {
            throw new IllegalArgumentException("不能删除未分类");
        }
        if (directoryMapper.countByPath(path) == 0) {
            throw new IllegalArgumentException("目录不存在：" + path);
        }
        String prefix = path + "/";
        for (Directory directory : directoryMapper.listAll()) {
            if (directory.getPath().startsWith(prefix)) {
                throw new IllegalArgumentException("目录包含子目录，无法删除：" + path);
            }
        }
        if (postMapper.countByDirPrefix(path, prefix) > 0) {
            throw new IllegalArgumentException("目录下仍有文章，无法删除：" + path);
        }
        directoryMapper.deleteByPath(path);
    }

    public MoveResult movePosts(List<Long> postIds, String rawTargetDir) {
        if (postIds == null || postIds.isEmpty()) {
            throw new IllegalArgumentException("请先选择要移动的文章");
        }
        String target = normalize(rawTargetDir);
        if (!target.isEmpty() && directoryMapper.countByPath(target) == 0) {
            throw new IllegalArgumentException("目标目录不存在：" + target);
        }
        int moved = 0;
        int failed = 0;
        for (Long postId : postIds) {
            if (postId == null) {
                failed++;
                continue;
            }
            int changed = postMapper.updateDirPath(postId, target);
            if (changed > 0) {
                moved += changed;
            } else {
                failed++;
            }
        }
        return new MoveResult(moved, failed);
    }

    public List<String> allPaths() {
        List<String> paths = new ArrayList<>();
        for (Directory directory : directoryMapper.listAll()) {
            paths.add(directory.getPath());
        }
        return paths;
    }

    public List<DirNode> adminTree() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (DirCountRow row : postMapper.selectDirCounts()) {
            if (row.getDirPath() != null && !row.getDirPath().isBlank()) {
                counts.put(row.getDirPath(), row.getPostCount());
            }
        }
        for (Directory directory : directoryMapper.listAll()) {
            counts.putIfAbsent(directory.getPath(), 0);
        }
        return DirTree.flatten(counts);
    }

    public long rootPostCount() {
        return postMapper.countByDirPrefixExcludingDeleted("", "/");
    }

    public void backfillFromPosts() {
        for (String dir : postMapper.selectDistinctNonEmptyDirs()) {
            if (dir != null && !dir.isBlank()) {
                ensureDirectories(dir);
            }
        }
        for (Directory directory : directoryMapper.listAll()) {
            ensureDirectories(directory.getPath());
        }
    }

    public record MoveResult(int moved, int failed) {
    }
}
