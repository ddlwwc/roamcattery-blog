package com.roamcattery.blog.theme;

import java.util.List;

public class ThemeDefinition {

    private final String id;
    private final String name;
    private final String description;
    private final String layout;
    private final List<String> colors;

    public ThemeDefinition(String id, String name, String description, String layout, List<String> colors) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.layout = layout;
        this.colors = List.copyOf(colors);
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getLayout() {
        return layout;
    }

    public List<String> getColors() {
        return colors;
    }

    public String getIndexTemplate() {
        return "themes/" + id + "/index";
    }

    public String getPostTemplate() {
        return "themes/" + id + "/post";
    }

    public String getListTemplate() {
        return "themes/" + id + "/list";
    }
}
