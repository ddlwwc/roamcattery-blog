package com.roamcattery.blog.post;

import com.roamcattery.blog.config.JwtService;
import com.roamcattery.blog.render.MarkdownRenderer;
import com.roamcattery.blog.theme.ThemeService;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class PostController {

    private final PostService postService;
    private final MarkdownRenderer markdownRenderer;
    private final FileStorageService fileStorageService;
    private final JwtService jwtService;
    private final ThemeService themeService;
    private final int pageSize;

    public PostController(PostService postService, MarkdownRenderer markdownRenderer,
                          FileStorageService fileStorageService, JwtService jwtService,
                          ThemeService themeService,
                          @Value("${blog.page-size:10}") int pageSize) {
        this.postService = postService;
        this.markdownRenderer = markdownRenderer;
        this.fileStorageService = fileStorageService;
        this.jwtService = jwtService;
        this.themeService = themeService;
        this.pageSize = pageSize;
    }

    @GetMapping("/")
    public String index(@RequestParam(defaultValue = "1") long page,
                        @RequestParam(defaultValue = "") String dir,
                        HttpServletRequest request,
                        Model model) {
        String currentDir = normalizeDir(dir);
        model.addAttribute("page", postService.pagePublished(Math.max(1, page), pageSize, currentDir));
        model.addAttribute("currentDir", currentDir);
        model.addAttribute("dirTree", DirTree.flatten(postService.publishedDirCounts()));
        model.addAttribute("totalPublished", postService.countPublished());
        return themeService.indexTemplate(request);
    }

    @GetMapping("/posts/{id}")
    public String post(@PathVariable long id, HttpServletRequest request, Model model) {
        Post post = postService.get(id);
        if (post == null || post.isDraft()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("post", post);
        model.addAttribute("html", markdownRenderer.render(post.getContentMd()));
        return themeService.postTemplate(request);
    }

    @GetMapping("/files/{id}")
    public ResponseEntity<Resource> pdf(@PathVariable long id, HttpServletRequest request) {
        Post post = postService.get(id);
        boolean admin = jwtService.isAuthenticated(request);
        if (post == null || !post.isPdf() || (post.isDraft() && !admin)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Resource resource = fileStorageService.load(post.getFilePath());
        if (resource == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        ContentDisposition disposition = ContentDisposition.inline()
                .filename(post.getTitle() + ".pdf", StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(resource);
    }

    private static String normalizeDir(String dir) {
        if (dir == null) {
            return "";
        }
        String value = dir.trim().replace('\\', '/');
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }
}
