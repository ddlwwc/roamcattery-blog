package com.roamcattery.blog.post;

import java.util.Locale;

public final class ArticleText {

    private ArticleText() {
    }

    public static String cleanFileName(String name) {
        if (name == null) {
            return "";
        }
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        return slash >= 0 ? name.substring(slash + 1) : name;
    }

    public static String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public static String baseName(String fileName) {
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : (dot == 0 ? "" : fileName);
        base = base.strip();
        return base.isEmpty() ? "未命名" : truncate(base, 255);
    }

    public static String titleFromMarkdown(String markdown, String fallback) {
        if (markdown != null) {
            String body = markdown.replaceFirst("(?ms)^---\\R.*?^---\\R", "");
            for (String line : body.split("\\R")) {
                String trimmed = line.strip();
                if (trimmed.isEmpty()) {
                    continue;
                }
                if (trimmed.startsWith("# ")) {
                    String heading = trimmed.substring(2).strip();
                    if (!heading.isEmpty()) {
                        return truncate(heading, 255);
                    }
                }
                break;
            }
        }
        return truncate(fallback, 255);
    }

    public static String excerpt(String markdown, int maxLength) {
        if (markdown == null || markdown.isBlank()) {
            return "";
        }
        String text = markdown
                .replaceAll("(?ms)^---\\R.*?^---\\R", " ")
                .replaceAll("(?s)```.*?```", " ")
                .replaceAll("(?m)^#{1,6}\\s*", "")
                .replaceAll("(?m)^\\s*>\\s?", "")
                .replaceAll("!\\[[^\\]]*]\\([^)]*\\)", " ")
                .replaceAll("\\[([^\\]]+)]\\([^)]*\\)", "$1")
                .replaceAll("[*_`~#]", "")
                .replaceAll("\\s+", " ")
                .strip();
        if (text.isEmpty()) {
            return "";
        }
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "…";
    }

    public static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
