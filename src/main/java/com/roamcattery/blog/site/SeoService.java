package com.roamcattery.blog.site;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.roamcattery.blog.config.TimeConfig;
import com.roamcattery.blog.post.Post;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class SeoService {

    private final ObjectMapper objectMapper;

    public SeoService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String description(Post post) {
        if (post.getSummary() != null && !post.getSummary().isBlank()) {
            return post.getSummary().strip();
        }
        String text = post.getContentText() == null ? "" : post.getContentText().replaceAll("\\s+", " ").strip();
        if (text.length() <= 160) {
            return text;
        }
        return text.substring(0, 160);
    }

    public String iso(LocalDateTime dateTime) {
        if (dateTime == null) {
            return null;
        }
        return dateTime.atZone(TimeConfig.ZONE).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    public String jsonLd(Post post, String canonicalUrl) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("@context", "https://schema.org");
        data.put("@type", "BlogPosting");
        data.put("headline", post.getTitle());
        data.put("description", description(post));
        data.put("url", canonicalUrl);
        Map<String, Object> page = new LinkedHashMap<>();
        page.put("@type", "WebPage");
        page.put("@id", canonicalUrl);
        data.put("mainEntityOfPage", page);
        data.put("datePublished", iso(post.getPublishedAt()));
        data.put("dateModified", iso(post.getUpdatedAt() != null ? post.getUpdatedAt() : post.getPublishedAt()));
        Map<String, Object> author = new LinkedHashMap<>();
        author.put("@type", "Organization");
        author.put("name", "Roamcattery");
        data.put("author", author);
        data.put("publisher", author);
        try {
            return objectMapper.writeValueAsString(data)
                    .replace("<", "\\u003c")
                    .replace(">", "\\u003e")
                    .replace("&", "\\u0026");
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("生成文章结构化数据失败", e);
        }
    }
}
