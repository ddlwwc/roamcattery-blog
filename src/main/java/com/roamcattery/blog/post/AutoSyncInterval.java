package com.roamcattery.blog.post;

public enum AutoSyncInterval {
    OFF(0, "关闭"),
    HOURLY(1, "每 1 小时"),
    EVERY_6_HOURS(6, "每 6 小时"),
    DAILY(24, "每 24 小时");

    private final int hours;
    private final String label;

    AutoSyncInterval(int hours, String label) {
        this.hours = hours;
        this.label = label;
    }

    public int getHours() {
        return hours;
    }

    public String getLabel() {
        return label;
    }

    public static AutoSyncInterval parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return OFF;
        }
        for (AutoSyncInterval value : values()) {
            if (value.name().equalsIgnoreCase(raw.trim())) {
                return value;
            }
        }
        return OFF;
    }
}
