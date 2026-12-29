package com.roamcattery.blog.site;

import com.roamcattery.blog.post.Post;
import com.roamcattery.blog.post.PostService;
import com.roamcattery.blog.post.TagCountRow;
import com.roamcattery.blog.post.TagService;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class SitemapService {

    private final PostService postService;
    private final TagService tagService;
    private final SiteUrlService siteUrlService;
    private final SeoService seoService;

    public SitemapService(PostService postService, TagService tagService,
                          SiteUrlService siteUrlService, SeoService seoService) {
        this.postService = postService;
        this.tagService = tagService;
        this.siteUrlService = siteUrlService;
        this.seoService = seoService;
    }

    public String sitemap() {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        appendUrl(xml, siteUrlService.url("/"), null);
        appendUrl(xml, siteUrlService.url("/archive"), null);
        appendUrl(xml, siteUrlService.url("/tags"), null);
        List<TagCountRow> tags = tagService.publishedCounts();
        for (TagCountRow tag : tags) {
            if (tag.getPostCount() != null && tag.getPostCount() > 0) {
                appendUrl(xml, siteUrlService.tagUrl(tag.getName()), null);
            }
        }
        for (Post post : postService.publishedPostsForListing()) {
            LocalDateTime modified = post.getUpdatedAt() != null ? post.getUpdatedAt() : post.getPublishedAt();
            appendUrl(xml, siteUrlService.url("/posts/" + post.getId()), seoService.iso(modified));
        }
        xml.append("</urlset>\n");
        return xml.toString();
    }

    public String robots() {
        return "User-agent: *\n"
                + "Disallow: /admin\n"
                + "Disallow: /search\n"
                + "\n"
                + "Sitemap: " + siteUrlService.url("/sitemap.xml") + "\n";
    }

    private static void appendUrl(StringBuilder xml, String loc, String lastmod) {
        xml.append("<url><loc>").append(FeedService.escape(loc)).append("</loc>");
        if (lastmod != null) {
            xml.append("<lastmod>").append(FeedService.escape(lastmod)).append("</lastmod>");
        }
        xml.append("</url>\n");
    }
}
