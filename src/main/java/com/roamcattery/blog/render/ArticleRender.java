package com.roamcattery.blog.render;

import java.util.List;

public class ArticleRender {

    private final String html;
    private final List<TocItem> toc;

    public ArticleRender(String html, List<TocItem> toc) {
        this.html = html;
        this.toc = toc;
    }

    public String getHtml() {
        return html;
    }

    public List<TocItem> getToc() {
        return toc;
    }
}
