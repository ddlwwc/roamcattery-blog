package com.roamcattery.blog.post;

public class DirNode {

    private final String name;
    private final String path;
    private final int totalCount;
    private final int depth;

    public DirNode(String name, String path, int totalCount, int depth) {
        this.name = name;
        this.path = path;
        this.totalCount = totalCount;
        this.depth = depth;
    }

    public String getName() {
        return name;
    }

    public String getPath() {
        return path;
    }

    public int getTotalCount() {
        return totalCount;
    }

    public int getDepth() {
        return depth;
    }
}
