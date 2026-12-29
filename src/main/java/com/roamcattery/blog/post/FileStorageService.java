package com.roamcattery.blog.post;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;
import com.roamcattery.blog.config.TimeConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

@Service
public class FileStorageService {

    private static final DateTimeFormatter MEDIA_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final java.util.regex.Pattern MEDIA_PATH = java.util.regex.Pattern.compile(
            "^\\d{4}/\\d{2}/[a-f0-9-]{36}\\.(jpg|jpeg|png|webp|gif)$");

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
            return formatSize(Files.size(path));
        } catch (Exception e) {
            return null;
        }
    }

    public List<MediaImage> listImages() {
        Path base = imageRoot().normalize();
        if (!Files.isDirectory(base)) {
            return List.of();
        }
        List<MediaImage> images = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(base, 3)) {
            stream.filter(Files::isRegularFile).forEach(path -> {
                String relative = base.relativize(path).toString().replace('\\', '/');
                if (!MEDIA_PATH.matcher(relative).matches()) {
                    return;
                }
                try {
                    LocalDateTime uploadedAt = Files.getLastModifiedTime(path).toInstant()
                            .atZone(TimeConfig.ZONE).toLocalDateTime();
                    long bytes = Files.size(path);
                    images.add(new MediaImage(relative, "/media/" + relative, path.getFileName().toString(),
                            uploadedAt, uploadedAt.format(MEDIA_TIME_FORMAT), bytes, formatSize(bytes)));
                } catch (IOException ignored) {
                    // 跳过读取失败的单个文件
                }
            });
        } catch (IOException ignored) {
            return List.of();
        }
        images.sort(Comparator.comparing(MediaImage::getUploadedAt).reversed()
                .thenComparing(MediaImage::getRelativePath, Comparator.reverseOrder()));
        return images;
    }

    public boolean deleteImage(String relativePath) {
        if (relativePath == null || !MEDIA_PATH.matcher(relativePath).matches()) {
            return false;
        }
        Path base = imageRoot().normalize();
        Path path = base.resolve(relativePath).normalize();
        if (!path.startsWith(base) || !Files.isRegularFile(path)) {
            return false;
        }
        try {
            Files.delete(path);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public static boolean isValidMediaPath(String relativePath) {
        return relativePath != null && MEDIA_PATH.matcher(relativePath).matches();
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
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
