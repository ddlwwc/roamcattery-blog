package com.roamcattery.blog.render;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.commonmark.Extension;
import org.commonmark.ext.autolink.AutolinkExtension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Heading;
import org.commonmark.node.Image;
import org.commonmark.node.Node;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.jsoup.nodes.Document;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Component;

@Component
public class MarkdownRenderer {

    private static final Pattern CODE_BLOCK =
            Pattern.compile("<pre><code([^>]*)>(.*?)</code></pre>", Pattern.DOTALL);
    private static final String SANITIZE_BASE_URI = "https://roamcattery.invalid/";
    private static final Document.OutputSettings OUTPUT_SETTINGS =
            new Document.OutputSettings().prettyPrint(false);
    private static final Safelist SAFELIST = Safelist.relaxed()
            .addTags("details", "summary", "figure", "figcaption", "del", "ins", "mark",
                    "kbd", "samp", "var", "time", "abbr")
            .addAttributes(":all", "class", "id", "title", "lang", "dir")
            .addAttributes("a", "target", "rel")
            .addAttributes("img", "loading", "decoding", "width", "height")
            .addAttributes("details", "open")
            .addAttributes("table", "align")
            .addAttributes("th", "align", "colspan", "rowspan")
            .addAttributes("td", "align", "colspan", "rowspan")
            .addProtocols("a", "href", "#", "http", "https", "mailto", "tel")
            .addProtocols("img", "src", "http", "https")
            .preserveRelativeLinks(true);

    private final List<Extension> extensions;
    private final Parser parser;
    private final HtmlRenderer renderer;

    public MarkdownRenderer() {
        this.extensions = List.of(
                TablesExtension.create(),
                StrikethroughExtension.create(),
                AutolinkExtension.create());
        this.parser = Parser.builder().extensions(extensions).build();
        this.renderer = HtmlRenderer.builder()
                .extensions(extensions)
                .attributeProviderFactory(context -> (node, tagName, attributes) -> {
                    if (node instanceof Image) {
                        attributes.put("loading", "lazy");
                        attributes.put("decoding", "async");
                    }
                })
                .build();
    }

    public String render(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return "";
        }
        return sanitize(renderer.render(parser.parse(markdown)));
    }

    public ArticleRender renderArticle(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return new ArticleRender("", List.of());
        }
        Node document = parser.parse(markdown);
        IdentityHashMap<Node, String> headingIds = new IdentityHashMap<>();
        List<TocItem> toc = new ArrayList<>();
        document.accept(new HeadingCollector(headingIds, toc));

        HtmlRenderer articleRenderer = HtmlRenderer.builder()
                .extensions(extensions)
                .attributeProviderFactory(context -> (node, tagName, attributes) -> {
                    if (node instanceof Heading) {
                        String id = headingIds.get(node);
                        if (id != null) {
                            attributes.put("id", id);
                        }
                    } else if (node instanceof Image) {
                        attributes.put("loading", "lazy");
                        attributes.put("decoding", "async");
                    }
                })
                .build();
        String html = wrapCodeBlocks(sanitize(articleRenderer.render(document)));
        return new ArticleRender(html, toc);
    }

    private static String sanitize(String html) {
        return Jsoup.clean(html, SANITIZE_BASE_URI, SAFELIST, OUTPUT_SETTINGS);
    }

    private static String wrapCodeBlocks(String html) {
        Matcher matcher = CODE_BLOCK.matcher(html);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String replacement = "<div class=\"code-block\">"
                    + "<button type=\"button\" class=\"copy-code-btn\" data-copy-code aria-label=\"复制代码\">复制</button>"
                    + "<pre><code" + matcher.group(1) + ">" + matcher.group(2) + "</code></pre>"
                    + "</div>";
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static final class HeadingCollector extends AbstractVisitor {

        private final IdentityHashMap<Node, String> ids;
        private final List<TocItem> toc;
        private final Set<String> used = new HashSet<>();
        private boolean seenH2;

        private HeadingCollector(IdentityHashMap<Node, String> ids, List<TocItem> toc) {
            this.ids = ids;
            this.toc = toc;
        }

        @Override
        public void visit(Heading heading) {
            if (heading.getLevel() == 2 || heading.getLevel() == 3) {
                if (heading.getLevel() == 2) {
                    seenH2 = true;
                }
                String text = headingText(heading).replaceAll("\\s+", " ").strip();
                String base = slug(text);
                String id = base;
                int suffix = 2;
                while (!used.add(id)) {
                    id = base + "-" + suffix++;
                }
                ids.put(heading, id);
                int tocLevel = heading.getLevel() == 3 && !seenH2 ? 2 : heading.getLevel();
                toc.add(new TocItem(id, text, tocLevel));
            }
        }

        private static String headingText(Node heading) {
            StringBuilder text = new StringBuilder();
            heading.accept(new AbstractVisitor() {
                @Override
                public void visit(Text node) {
                    text.append(node.getLiteral());
                }

                @Override
                public void visit(Code node) {
                    text.append(node.getLiteral());
                }

                @Override
                public void visit(SoftLineBreak node) {
                    text.append(' ');
                }

                @Override
                public void visit(HardLineBreak node) {
                    text.append(' ');
                }
            });
            return text.toString().strip();
        }

        private static String slug(String text) {
            String value = text.toLowerCase(Locale.ROOT)
                    .replaceAll("[^\\p{L}\\p{N}]+", "-")
                    .replaceAll("^-+|-+$", "");
            return value.isEmpty() ? "section" : value;
        }
    }
}
