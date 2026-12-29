package com.roamcattery.blog.post;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

@Service
public class FileStorageService {

    private final Path root;

    public FileStorageService(@Value("${blog.upload-dir:data/uploads}") String dir) {
        this.root = Path.of(dir).toAbsolutePath().normalize();
    }

    public String storePdf(byte[] bytes) {
        try {
            Files.createDirectories(root);
            String name = UUID.randomUUID() + ".pdf";
            Files.write(root.resolve(name), bytes);
            return name;
        } catch (IOException e) {
            throw new UncheckedIOException("保存 PDF 文件失败", e);
        }
    }

    public void delete(String storedName) {
        if (storedName == null || storedName.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(resolve(storedName));
        } catch (IOException ignored) {
            // 删除本地附件失败不影响数据库记录删除
        }
    }

    public Resource load(String storedName) {
        if (storedName == null || storedName.isBlank()) {
            return null;
        }
        Path path = resolve(storedName);
        return Files.isRegularFile(path) ? new FileSystemResource(path) : null;
    }

    private Path resolve(String storedName) {
        Path path = root.resolve(storedName).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("非法文件路径");
        }
        return path;
    }
}
