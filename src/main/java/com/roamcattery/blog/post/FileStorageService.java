package com.roamcattery.blog.post;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Locale;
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

    public String storeImage(byte[] bytes, String extension, LocalDate date) {
        String ext = extension.toLowerCase(Locale.ROOT);
        String year = String.format("%04d", date.getYear());
        String month = String.format("%02d", date.getMonthValue());
        try {
            Path dir = imageRoot().resolve(year).resolve(month);
            Files.createDirectories(dir);
            String name = UUID.randomUUID() + "." + ext;
            Files.write(dir.resolve(name), bytes);
            return year + "/" + month + "/" + name;
        } catch (IOException e) {
            throw new UncheckedIOException("保存图片文件失败", e);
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

    public Resource loadImage(String year, String month, String filename) {
        if (year == null || !year.matches("\\d{4}")
                || month == null || !month.matches("\\d{2}")
                || filename == null || !filename.matches("[a-f0-9-]{36}\\.(jpg|jpeg|png|webp|gif)")) {
            return null;
        }
        Path base = imageRoot().normalize();
        Path path = base.resolve(year).resolve(month).resolve(filename).normalize();
        if (!path.startsWith(base) || !Files.isRegularFile(path)) {
            return null;
        }
        return new FileSystemResource(path);
    }

    public String sizeText(String storedName) {
        if (storedName == null || storedName.isBlank()) {
            return null;
        }
        try {
            Path path = resolve(storedName);
            if (!Files.isRegularFile(path)) {
                return null;
            }
            long bytes = Files.size(path);
            if (bytes < 1024) {
                return bytes + " B";
            }
            if (bytes < 1024 * 1024) {
                return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
            }
            return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
        } catch (Exception e) {
            return null;
        }
    }

    private Path imageRoot() {
        return root.resolve("images");
    }

    private Path resolve(String storedName) {
        Path path = root.resolve(storedName).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("非法文件路径");
        }
        return path;
    }
}
