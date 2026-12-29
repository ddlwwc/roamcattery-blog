package com.roamcattery.blog.site;

import com.roamcattery.blog.post.Post;
import java.util.List;

public class ArchiveMonth {

    private final int month;
    private final List<Post> posts;

    public ArchiveMonth(int month, List<Post> posts) {
        this.month = month;
        this.posts = posts;
    }

    public int getMonth() {
        return month;
    }

    public List<Post> getPosts() {
        return posts;
    }

    public String getLabel() {
        return month + " 月";
    }
}
