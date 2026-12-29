package com.roamcattery.blog.post;

final class RedirectUtils {

    private RedirectUtils() {
    }

    static String safeLocal(String redirect, String fallback) {
        if (redirect == null) {
            return fallback;
        }
        String value = redirect.trim();
        if (!value.startsWith("/") || value.startsWith("//")
                || value.contains("\r") || value.contains("\n")) {
            return fallback;
        }
        return value;
    }
}
