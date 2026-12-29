package com.roamcattery.blog.post;

public enum PostStatusFilter {
    ALL("all", "全部"),
    PUBLISHED("published", "已发布"),
    DRAFT("draft", "草稿"),
    SCHEDULED("scheduled", "定时发布");

    private final String key;
    private final String label;

    PostStatusFilter(String key, String label) {
        this.key = key;
        this.label = label;
    }

    public String getKey() {
        return key;
    }

    public String getLabel() {
        return label;
    }

    public static PostStatusFilter parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return ALL;
        }
        for (PostStatusFilter value : values()) {
            if (value.key.equalsIgnoreCase(raw.trim())) {
                return value;
            }
        }
        return ALL;
    }
}
