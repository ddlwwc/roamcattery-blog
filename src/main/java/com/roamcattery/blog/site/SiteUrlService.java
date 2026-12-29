package com.roamcattery.blog.site;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class SiteUrlService {

    private static final Pattern SCHEME = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*:.*");
    private static final Pattern ATTR = Pattern.compile("(?i)(href|src)\\s*=\\s*\"([^\"]*)\"");

    private final String baseUrl;

    public SiteUrlService(@Value("${blog.site-url:http://localhost:8080}") String configured) {
        String value = configured == null ? "" : configured.trim();
        if (value.isEmpty()) {
            value = "http://localhost:8080";
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        this.baseUrl = value;
    }

    public String baseUrl() {
        return baseUrl;
    }

    public String url(String path) {
        if (path == null || path.isEmpty() || "/".equals(path)) {
            return baseUrl + "/";
        }
        return baseUrl + (path.startsWith("/") ? path : "/" + path);
    }

    public String absolute(String reference) {
        if (reference == null) {
            return "";
        }
        String value = reference.trim();
        if (value.isEmpty() || value.startsWith("#")) {
            return value;
        }
        if (value.startsWith("//")) {
            int colon = baseUrl.indexOf(':');
            String scheme = colon > 0 ? baseUrl.substring(0, colon) : "https";
            return scheme + ":" + value;
        }
        if (SCHEME.matcher(value).matches()) {
            return value;
        }
        if (value.startsWith("/")) {
            return baseUrl + value;
        }
        return baseUrl + "/" + value;
    }

    public String absoluteHtmlUrls(String html) {
        if (html == null || html.isEmpty()) {
            return "";
        }
        Matcher matcher = ATTR.matcher(html);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String converted = absolute(matcher.group(2));
            matcher.appendReplacement(result,
                    Matcher.quoteReplacement(matcher.group(1) + "=\"" + converted + "\""));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    public String tagUrl(String tagName) {
        return url("/tags/" + encodePath(tagName));
    }

    public static String encodePath(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8)
                .replace("+", "%20");
    }
}
