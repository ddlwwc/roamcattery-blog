package com.roamcattery.blog.post;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ArticleTextTest {

    @Test
    void titlePrefersFirstH1AfterFrontMatter() {
        assertEquals("Hello", ArticleText.titleFromMarkdown("---\ntitle: x\n---\n\n# Hello\n正文", "file"));
    }

    @Test
    void titleFallsBackToFileNameWithoutHeading() {
        assertEquals("note", ArticleText.titleFromMarkdown("正文没有标题", "note"));
    }

    @Test
    void excerptStripsMarkdown() {
        String excerpt = ArticleText.excerpt("# 标题\n\n**粗体** [链接](https://x.com)\n\n> 引用", 20);
        assertFalse(excerpt.contains("#"));
        assertFalse(excerpt.contains("http"));
        assertTrue(excerpt.contains("链接"));
        assertTrue(ArticleText.excerpt("一二三四五六", 3).endsWith("…"));
    }

    @Test
    void cleansFileNameAndExtension() {
        assertEquals("a.pdf", ArticleText.cleanFileName("C:\\tmp\\a.pdf"));
        assertEquals("a.pdf", ArticleText.cleanFileName("/tmp/a.pdf"));
        assertEquals("pdf", ArticleText.extension("a.PDF"));
        assertEquals("a", ArticleText.baseName("a.pdf"));
        assertEquals("未命名", ArticleText.baseName(".pdf"));
    }
}
