package com.roamcattery.blog.render;

public class TocItem {

    private final String id;
    private final String text;
    private final int level;

    public TocItem(String id, String text, int level) {
        this.id = id;
        this.text = text;
        this.level = level;
    }

    public String getId() {
        return id;
    }

    public String getText() {
        return text;
    }

    public int getLevel() {
        return level;
    }
}
