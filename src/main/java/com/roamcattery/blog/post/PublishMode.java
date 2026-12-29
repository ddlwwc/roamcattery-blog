package com.roamcattery.blog.post;

import java.util.Locale;

public enum PublishMode {
    PUBLISH,
    DRAFT,
    SCHEDULED;

    public static PublishMode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
