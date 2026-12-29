package com.roamcattery.blog.post;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

class UploadServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void uploadsMarkdownBatchAndPdfIndependently() throws Exception {
        PostService postService = mock(PostService.class);
        FileStorageService storage = new FileStorageService(tempDir.toString());
        UploadService service = new UploadService(postService, storage);

        MultipartFile md = new MockMultipartFile("files", "第一篇.md", "text/markdown",
                ("\uFEFF# 我的标题\n\n## 小节\n\n正文内容").getBytes(StandardCharsets.UTF_8));
        MultipartFile txt = new MockMultipartFile("files", "notes.txt", "text/plain",
                "普通文本内容".getBytes(StandardCharsets.UTF_8));
        MultipartFile pdf = new MockMultipartFile("files", "手册.pdf", "application/pdf",
                "%PDF-1.4\n%%EOF".getBytes(StandardCharsets.UTF_8));
        MultipartFile bad = new MockMultipartFile("files", "image.png", "image/png", new byte[]{1, 2, 3});

        UploadService.Result result = service.upload(new MultipartFile[]{md, txt, pdf, bad});

        assertEquals(3, result.created());
        assertEquals(1, result.failed());
        assertTrue(result.errors().get(0).contains("不支持的文件类型"));

        ArgumentCaptor<Post> captor = ArgumentCaptor.forClass(Post.class);
        verify(postService, times(3)).save(captor.capture());
        List<Post> saved = captor.getAllValues();

        assertEquals("我的标题", saved.get(0).getTitle());
        assertEquals("MARKDOWN", saved.get(0).getKind());
        assertTrue(saved.get(0).getContentMd().startsWith("# 我的标题"));
        assertFalse(saved.get(0).getContentMd().startsWith("\uFEFF"));
        assertNotNull(saved.get(0).getSummary());

        assertEquals("notes", saved.get(1).getTitle());
        assertEquals("PDF", saved.get(2).getKind());
        assertEquals("手册", saved.get(2).getTitle());
        assertTrue(saved.get(2).getFilePath().endsWith(".pdf"));
        assertNotNull(storage.load(saved.get(2).getFilePath()));
    }

    @Test
    void rejectsFakePdf() {
        PostService postService = mock(PostService.class);
        FileStorageService storage = new FileStorageService(tempDir.toString());
        UploadService service = new UploadService(postService, storage);
        MultipartFile fake = new MockMultipartFile("files", "fake.pdf", "application/pdf",
                "not a pdf".getBytes(StandardCharsets.UTF_8));

        UploadService.Result result = service.upload(new MultipartFile[]{fake});

        assertEquals(0, result.created());
        assertEquals(1, result.failed());
        assertTrue(result.errors().get(0).contains("不是有效的 PDF"));
        verify(postService, never()).save(any());
    }
}
