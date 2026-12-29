package com.roamcattery.blog.site;

import com.roamcattery.blog.post.Post;
import com.roamcattery.blog.post.PostService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SitePagesController {

    private final PostService postService;
    private final FeedService feedService;
    private final SitemapService sitemapService;
    private final SiteUrlService siteUrlService;

    public SitePagesController(PostService postService, FeedService feedService,
                               SitemapService sitemapService, SiteUrlService siteUrlService) {
        this.postService = postService;
        this.feedService = feedService;
        this.sitemapService = sitemapService;
        this.siteUrlService = siteUrlService;
    }

    @GetMapping("/rss.xml")
    public ResponseEntity<String> rss() {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/rss+xml;charset=UTF-8"))
                .body(feedService.rss());
    }

    @GetMapping("/atom.xml")
    public ResponseEntity<String> atom() {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/atom+xml;charset=UTF-8"))
                .body(feedService.atom());
    }

    @GetMapping("/sitemap.xml")
    public ResponseEntity<String> sitemap() {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/xml;charset=UTF-8"))
                .body(sitemapService.sitemap());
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
        return "archive";
    }
}
