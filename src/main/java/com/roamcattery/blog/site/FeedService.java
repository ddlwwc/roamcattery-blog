package com.roamcattery.blog.site;

import com.roamcattery.blog.config.TimeConfig;
import com.roamcattery.blog.post.Post;
import com.roamcattery.blog.post.PostService;
import com.roamcattery.blog.render.MarkdownRenderer;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

@Service
public class FeedService {

    private static final int FEED_LIMIT = 20;
    private static final LocalDateTime EMPTY_FEED_TIME = LocalDateTime.of(1970, 1, 1, 0, 0);
    private static final DateTimeFormatter RFC_1123 =
            DateTimeFormatter.RFC_1123_DATE_TIME.withLocale(Locale.ENGLISH);

    private final PostService postService;
    private final MarkdownRenderer markdownRenderer;
    private final SiteUrlService siteUrlService;
    private final SeoService seoService;
    private final Clock clock;

    public FeedService(PostService postService, MarkdownRenderer markdownRenderer,
                       SiteUrlService siteUrlService, SeoService seoService, Clock clock) {
        this.postService = postService;
        this.markdownRenderer = markdownRenderer;
        this.siteUrlService = siteUrlService;
        this.seoService = seoService;
        this.clock = clock;
    }

    public String rss() {
        List<Post> posts = postService.latestPublished(FEED_LIMIT);
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<rss version=\"2.0\" xmlns:atom=\"http://www.w3.org/2005/Atom\" ")
                .append("xmlns:content=\"http://purl.org/rss/1.0/modules/content/\">\n");
        xml.append("<channel>\n");
        xml.append("<title>Roamcattery</title>\n");
        xml.append("<link>").append(escape(siteUrlService.url("/"))).append("</link>\n");
        xml.append("<description>记录技术、生活与猫的一些笔记</description>\n");
        xml.append("<language>zh-CN</language>\n");
        xml.append("<atom:link href=\"").append(escape(siteUrlService.url("/rss.xml")))
                .append("\" rel=\"self\" type=\"application/rss+xml\"/>\n");
        LocalDateTime buildTime = posts.isEmpty() ? EMPTY_FEED_TIME : posts.get(0).getPublishedAt();
        xml.append("<lastBuildDate>").append(rfc1123(buildTime)).append("</lastBuildDate>\n");
        for (Post post : posts) {
            String url = siteUrlService.url("/posts/" + post.getId());
            xml.append("<item>\n");
            xml.append("<title>").append(escape(post.getTitle())).append("</title>\n");
            xml.append("<link>").append(escape(url)).append("</link>\n");
            xml.append("<guid isPermaLink=\"true\">").append(escape(url)).append("</guid>\n");
            xml.append("<pubDate>").append(rfc1123(post.getPublishedAt())).append("</pubDate>\n");
            xml.append("<description>").append(escape(seoService.description(post))).append("</description>\n");
            if (!post.isPdf()) {
                String full = siteUrlService.absoluteHtmlUrls(markdownRenderer.render(post.getContentMd()));
                xml.append("<content:encoded>").append(escape(full)).append("</content:encoded>\n");
            }
            xml.append("</item>\n");
        }
        xml.append("</channel>\n</rss>\n");
        return xml.toString();
    }

    public String atom() {
        List<Post> posts = postService.latestPublished(FEED_LIMIT);
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<feed xmlns=\"http://www.w3.org/2005/Atom\">\n");
        xml.append("<title>Roamcattery</title>\n");
        xml.append("<id>").append(escape(siteUrlService.url("/"))).append("</id>\n");
        xml.append("<link href=\"").append(escape(siteUrlService.url("/")))
                .append("\" rel=\"alternate\" type=\"text/html\"/>\n");
        xml.append("<link href=\"").append(escape(siteUrlService.url("/atom.xml")))
                .append("\" rel=\"self\" type=\"application/atom+xml\"/>\n");
        LocalDateTime feedUpdated = EMPTY_FEED_TIME;
        if (!posts.isEmpty()) {
            LocalDateTime latest = posts.get(0).getPublishedAt();
            for (Post post : posts) {
                LocalDateTime candidate = post.getUpdatedAt() != null ? post.getUpdatedAt() : post.getPublishedAt();
                if (candidate != null && (latest == null || candidate.isAfter(latest))) {
                    latest = candidate;
                }
            }
            if (latest != null) {
                feedUpdated = latest;
            }
        }
        xml.append("<updated>").append(seoService.iso(feedUpdated)).append("</updated>\n");
        xml.append("<author><name>Roamcattery</name></author>\n");
        for (Post post : posts) {
            String url = siteUrlService.url("/posts/" + post.getId());
            LocalDateTime published = post.getPublishedAt();
            LocalDateTime updated = post.getUpdatedAt() != null ? post.getUpdatedAt() : published;
            xml.append("<entry>\n");
            xml.append("<title>").append(escape(post.getTitle())).append("</title>\n");
            xml.append("<id>").append(escape(url)).append("</id>\n");
            xml.append("<link href=\"").append(escape(url)).append("\" rel=\"alternate\" type=\"text/html\"/>\n");
            xml.append("<published>").append(seoService.iso(published)).append("</published>\n");
            xml.append("<updated>").append(seoService.iso(updated)).append("</updated>\n");
            xml.append("<summary>").append(escape(seoService.description(post))).append("</summary>\n");
            if (!post.isPdf()) {
                String full = siteUrlService.absoluteHtmlUrls(markdownRenderer.render(post.getContentMd()));
                xml.append("<content type=\"html\">").append(escape(full)).append("</content>\n");
            }
            xml.append("</entry>\n");
        }
        xml.append("</feed>\n");
        return xml.toString();
    }

    private static String rfc1123(LocalDateTime dateTime) {
        LocalDateTime value = dateTime == null ? LocalDateTime.now(TimeConfig.ZONE) : dateTime;
        return value.atZone(TimeConfig.ZONE).format(RFC_1123);
    }

    public static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
