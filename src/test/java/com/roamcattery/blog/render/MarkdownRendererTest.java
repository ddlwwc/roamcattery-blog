package com.roamcattery.blog.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    @Test
    void sanitizesDangerousHtmlAndJavascriptLinksWhileKeepingSafeHtml() {
        String markdown = """
                <script>alert(1)</script>

                <img src="x" onerror="alert(1)">

                [坏链接](javascript:alert(1))

                <details><summary>展开</summary><p>安全内容</p></details>

                <div style="color:red" class="note">说明</div>
                """;
        for (String html : new String[]{renderer.render(markdown), renderer.renderArticle(markdown).getHtml()}) {
            assertFalse(html.contains("<script"), html);
            assertFalse(html.contains("onerror"), html);
            assertFalse(html.toLowerCase().contains("javascript:"), html);
            assertFalse(html.contains("style="), html);
            assertTrue(html.contains("<details>"), html);
            assertTrue(html.contains("<summary>展开</summary>"), html);
            assertTrue(html.contains("class=\"note\""), html);
        }
        String safeImage = renderer.renderArticle("![图](/media/2026/12/aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa.png)").getHtml();
        assertTrue(safeImage.contains("src=\"/media/2026/12/aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa.png\""), safeImage);
        assertTrue(safeImage.contains("loading=\"lazy\""), safeImage);
        String safeLinks = renderer.render("[站内](/posts/123) [锚点](#section) [外部](https://example.com)");
        assertTrue(safeLinks.contains("href=\"/posts/123\""), safeLinks);
        assertTrue(safeLinks.contains("href=\"#section\""), safeLinks);
        assertTrue(safeLinks.contains("href=\"https://example.com\""), safeLinks);
    }
}
