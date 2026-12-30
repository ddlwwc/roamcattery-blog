package com.roamcattery.blog.site;

import com.roamcattery.blog.post.Post;
import com.roamcattery.blog.post.PostService;
import com.roamcattery.blog.post.TagService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.context.request.WebRequest;
import org.springframework.util.DigestUtils;
import java.nio.charset.StandardCharsets;

@Controller
public class SitePagesController {

    private final PostService postService;
    private final FeedService feedService;
    private final SitemapService sitemapService;
    private final SiteUrlService siteUrlService;
    private final TagService tagService;

    public SitePagesController(PostService postService, FeedService feedService,
                               SitemapService sitemapService, SiteUrlService siteUrlService,
                               TagService tagService) {
        this.postService = postService;
        this.feedService = feedService;
        this.sitemapService = sitemapService;
        this.siteUrlService = siteUrlService;
        this.tagService = tagService;
    }

    @GetMapping("/rss.xml")
    public ResponseEntity<String> rss(WebRequest request) {
        return cachedXml(request, version(false),
                MediaType.parseMediaType("application/rss+xml;charset=UTF-8"), feedService::rss);
    }

    @GetMapping("/atom.xml")
    public ResponseEntity<String> atom(WebRequest request) {
        return cachedXml(request, version(false),
                MediaType.parseMediaType("application/atom+xml;charset=UTF-8"), feedService::atom);
    }

    @GetMapping("/sitemap.xml")
    public ResponseEntity<String> sitemap(WebRequest request) {
        return cachedXml(request, version(true),
                MediaType.parseMediaType("application/xml;charset=UTF-8"), sitemapService::sitemap);
    }

    @GetMapping("/robots.txt")
    public ResponseEntity<String> robots() {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/plain;charset=UTF-8"))
                .body(sitemapService.robots());
    }

    @GetMapping("/archive")
    public String archive(Model model) {
        List<Post> posts = postService.publishedPostsForListing();
        Map<Integer, Map<Integer, List<Post>>> grouped = new LinkedHashMap<>();
        for (Post post : posts) {
            if (post.getPublishedAt() == null) {
                continue;
            }
            grouped.computeIfAbsent(post.getPublishedAt().getYear(), key -> new LinkedHashMap<>())
                    .computeIfAbsent(post.getPublishedAt().getMonthValue(), key -> new ArrayList<>())
                    .add(post);
        }
        List<ArchiveYear> years = new ArrayList<>();
        for (Map.Entry<Integer, Map<Integer, List<Post>>> yearEntry : grouped.entrySet()) {
            List<ArchiveMonth> months = new ArrayList<>();
            for (Map.Entry<Integer, List<Post>> monthEntry : yearEntry.getValue().entrySet()) {
                months.add(new ArchiveMonth(monthEntry.getKey(), monthEntry.getValue()));
            }
            years.add(new ArchiveYear(yearEntry.getKey(), months));
        }
        model.addAttribute("years", years);
        model.addAttribute("postCount", posts.size());
        model.addAttribute("canonicalUrl", siteUrlService.url("/archive"));
        model.addAttribute("metaDescription", "Roamcattery 文章归档，按年份和月份浏览全部已发布文章。");
        model.addAttribute("ogType", "website");
        model.addAttribute("ogTitle", "归档 · Roamcattery");
        return "archive";
    }

    private String version(boolean includeTags) {
        String posts = postService.publishedSignature();
        String source = siteUrlService.baseUrl() + "|" + posts
                + (includeTags ? "|" + tagService.publishedSignature() : "");
        return DigestUtils.md5DigestAsHex((source == null ? "" : source).getBytes(StandardCharsets.UTF_8));
    }

    private static ResponseEntity<String> cachedXml(WebRequest request, String etag,
                                                    MediaType contentType,
                                                    java.util.function.Supplier<String> body) {
        // 使用弱 ETag，避免 Tomcat 因为强 ETag 而跳过 gzip 压缩
        String quoted = "W/\"" + etag + "\"";
        CacheControl cacheControl = CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic();
        if (request.checkNotModified(quoted)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .cacheControl(cacheControl)
                    .eTag(quoted)
                    .build();
        }
        return ResponseEntity.ok()
                .contentType(contentType)
                .cacheControl(cacheControl)
                .eTag(quoted)
                .body(body.get());
    }
}
