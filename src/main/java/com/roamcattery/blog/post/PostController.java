package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.roamcattery.blog.config.JwtService;
import com.roamcattery.blog.site.SiteUrlService;
import com.roamcattery.blog.theme.ThemeService;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.CacheControl;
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
    private final FileStorageService fileStorageService;
    private final JwtService jwtService;
    private final ThemeService themeService;
    private final TagService tagService;
    private final SiteUrlService siteUrlService;
    private final PostViewService postViewService;
    private final int pageSize;

    public PostController(PostService postService,
                          FileStorageService fileStorageService, JwtService jwtService,
                          ThemeService themeService, TagService tagService,
                          SiteUrlService siteUrlService, PostViewService postViewService,
                          @Value("${blog.page-size:12}") int pageSize) {
        this.postService = postService;
        this.fileStorageService = fileStorageService;
        this.jwtService = jwtService;
        this.themeService = themeService;
        this.tagService = tagService;
        this.siteUrlService = siteUrlService;
        this.postViewService = postViewService;
        this.pageSize = pageSize;
    }

    @GetMapping("/")
    public String index(@RequestParam(defaultValue = "1") long page,
                        @RequestParam(defaultValue = "") String dir,
                        Model model) {
        String currentDir = normalizeDir(dir);
        IPage<Post> result = postService.pagePublished(Math.max(1, page), pageSize, currentDir);
        tagService.fillTags(result.getRecords());
        List<DirNode> fullTree = DirTree.flatten(postService.publishedDirCounts());
        List<DirNode> visibleTree = new ArrayList<>();
        for (DirNode node : fullTree) {
            if (node.getDepth() == 0 || currentDir.equals(node.getPath())
                    || currentDir.startsWith(node.getPath() + "/")) {
                visibleTree.add(node);
            }
        }
        model.addAttribute("page", result);
        model.addAttribute("currentDir", currentDir);
        model.addAttribute("dirTree", visibleTree);
        model.addAttribute("totalDirectories", fullTree.size());
        model.addAttribute("totalPublished",
                currentDir.isEmpty() ? result.getTotal() : postService.countPublished());
        model.addAttribute("canonicalUrl", siteUrlService.url("/"));
        model.addAttribute("metaDescription", "Roamcattery 的个人博客，记录技术、生活与猫的一些笔记。");
        model.addAttribute("ogType", "website");
        model.addAttribute("ogTitle", "Roamcattery");
        return themeService.indexTemplate();
    }

    @GetMapping("/posts/{id}")
    public String post(@PathVariable long id, Model model) {
        Post post = postService.get(id);
        if (post == null || post.isDraft()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        postViewService.fillPublic(model, post);
        return themeService.postTemplate();
    }

    @GetMapping("/search")
    public String search(@RequestParam(required = false) String q,
                         @RequestParam(defaultValue = "1") long page,
                         Model model) {
        String keyword = q == null ? "" : q.trim();
        if (keyword.isEmpty()) {
            Page<Post> empty = new Page<>(1, pageSize);
            empty.setRecords(List.of());
            empty.setTotal(0);
            model.addAttribute("page", empty);
        } else {
            IPage<Post> result = postService.searchPublished(keyword, Math.max(1, page), pageSize);
            tagService.fillTags(result.getRecords());
            model.addAttribute("page", result);
        }
        model.addAttribute("searchQuery", keyword);
        model.addAttribute("activeTagName", null);
        model.addAttribute("metaRobots", "noindex,follow");
        model.addAttribute("metaDescription", "搜索 Roamcattery 文章。");
        return themeService.listTemplate();
    }

    @GetMapping("/tags")
    public String tags(Model model) {
        model.addAttribute("tagCounts", tagService.publishedCounts());
        model.addAttribute("canonicalUrl", siteUrlService.url("/tags"));
        model.addAttribute("metaDescription", "按标签浏览 Roamcattery 的已发布文章。");
        model.addAttribute("ogType", "website");
        model.addAttribute("ogTitle", "标签 · Roamcattery");
        return "tags";
    }

    @GetMapping("/tags/{*name}")
    public String tagPage(@PathVariable String name,
                          @RequestParam(defaultValue = "1") long page,
                          Model model) {
        if (name.startsWith("/")) {
            name = name.substring(1);
        }
        Tag tag;
        try {
            tag = tagService.findByName(name);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (tag == null || postService.countPublishedByTag(tag.getId()) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        IPage<Post> result = postService.pagePublishedByTag(tag.getId(), Math.max(1, page), pageSize);
        tagService.fillTags(result.getRecords());
        model.addAttribute("page", result);
        model.addAttribute("activeTagName", tag.getName());
        model.addAttribute("searchQuery", null);
        model.addAttribute("canonicalUrl", siteUrlService.tagUrl(tag.getName()));
        model.addAttribute("metaDescription", "标签「" + tag.getName() + "」下的已发布文章。");
        model.addAttribute("ogType", "website");
        model.addAttribute("ogTitle", "标签：" + tag.getName());
        return themeService.listTemplate();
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
                .cacheControl(CacheControl.maxAge(java.time.Duration.ofHours(24)).cachePrivate())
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
