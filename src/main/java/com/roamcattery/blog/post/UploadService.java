package com.roamcattery.blog.post;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class UploadService {

    private static final long MAX_MARKDOWN_BYTES = 2L * 1024 * 1024;
    private static final long MAX_PDF_BYTES = 50L * 1024 * 1024;

    private final PostService postService;
    private final FileStorageService storage;

    public UploadService(PostService postService, FileStorageService storage) {
        this.postService = postService;
        this.storage = storage;
    }

    public Result upload(MultipartFile[] files) {
        int created = 0;
        List<String> errors = new ArrayList<>();
        if (files != null) {
            for (MultipartFile file : files) {
                if (file == null || file.isEmpty()) {
                    continue;
                }
                String name = ArticleText.cleanFileName(file.getOriginalFilename());
                if (name.isBlank()) {
                    name = "未命名文件";
                }
                try {
                    String ext = ArticleText.extension(name);
                    if ("pdf".equals(ext)) {
                        uploadPdf(file, name);
                    } else if ("md".equals(ext) || "markdown".equals(ext) || "txt".equals(ext)) {
                        uploadMarkdown(file, name);
                    } else {
                        errors.add(name + "：不支持的文件类型（仅支持 .md、.markdown、.txt、.pdf）");
                        continue;
                    }
                    created++;
                } catch (Exception e) {
                    String message = e.getMessage() == null ? "处理失败" : e.getMessage();
                    errors.add(name + "：" + message);
                }
            }
        }
        return new Result(created, errors);
    }

    private void uploadMarkdown(MultipartFile file, String name) throws IOException {
        if (file.getSize() > MAX_MARKDOWN_BYTES) {
            throw new IllegalArgumentException("文件超过 2MB 限制");
        }
        byte[] bytes = file.getBytes();
        if (bytes.length > MAX_MARKDOWN_BYTES) {
            throw new IllegalArgumentException("文件超过 2MB 限制");
        }
        String content = stripBom(new String(bytes, StandardCharsets.UTF_8)).strip();
        if (content.isEmpty()) {
            throw new IllegalArgumentException("文件内容为空");
        }
        Post post = new Post();
        post.setTitle(ArticleText.titleFromMarkdown(content, ArticleText.baseName(name)));
        post.setSummary(ArticleText.excerpt(content, 140));
        post.setContentMd(content);
        post.setKind("MARKDOWN");
        post.setDraft(false);
        post.setPublishedAt(LocalDateTime.now());
        postService.save(post);
    }

    private void uploadPdf(MultipartFile file, String name) throws IOException {
        if (file.getSize() > MAX_PDF_BYTES) {
            throw new IllegalArgumentException("文件超过 50MB 限制");
        }
        byte[] bytes = file.getBytes();
        if (bytes.length == 0) {
            throw new IllegalArgumentException("文件内容为空");
        }
        if (!startsWithPdfMagic(bytes)) {
            throw new IllegalArgumentException("不是有效的 PDF 文件");
        }
        String storedName = storage.storePdf(bytes);
        try {
            Post post = new Post();
            post.setTitle(ArticleText.baseName(name));
            post.setSummary("PDF 文档");
            post.setContentMd("");
            post.setKind("PDF");
            post.setFilePath(storedName);
            post.setDraft(false);
            post.setPublishedAt(LocalDateTime.now());
            postService.save(post);
        } catch (RuntimeException e) {
            storage.delete(storedName);
            throw e;
        }
    }

    private static boolean startsWithPdfMagic(byte[] bytes) {
        byte[] magic = {'%', 'P', 'D', 'F', '-'};
        if (bytes.length < magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if (bytes[i] != magic[i]) {
                return false;
            }
        }
        return true;
    }

    private static String stripBom(String text) {
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    public record Result(int created, List<String> errors) {
        public int failed() {
            return errors.size();
        }
    }
}
