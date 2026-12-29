package com.roamcattery.blog.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MarkdownRendererTest {

    private final MarkdownRenderer renderer = new MarkdownRenderer();

    @Test
    void rendersHeadingsListsCodeTablesAndStrikethrough() {
        String html = renderer.render("""
                # 标题

                - 一
                - 二

                | a | b |
                | - | - |
                | 1 | 2 |

                ~~旧~~ [链接](https://example.com)
                """);
        assertTrue(html.contains("<h1>标题</h1>"));
        assertTrue(html.contains("<li>一</li>"));
        assertTrue(html.contains("<table>"));
        assertTrue(html.contains("<del>旧</del>"));
        assertTrue(html.contains("<a href=\"https://example.com\">链接</a>"));
    }

    @Test
    void blankInputRendersEmpty() {
        assertEquals("", renderer.render(null));
        assertEquals("", renderer.render("  "));
    }
}
