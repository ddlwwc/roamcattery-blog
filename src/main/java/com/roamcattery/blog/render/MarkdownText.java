package com.roamcattery.blog.render;

import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.BlockQuote;
import org.commonmark.node.Code;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Heading;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.ListItem;
import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;

public final class MarkdownText {

    private static final Parser PARSER = Parser.builder().build();

    private MarkdownText() {
    }

    public static String toPlainText(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return "";
        }
        Node document = PARSER.parse(markdown);
        Collector collector = new Collector();
        document.accept(collector);
        return collector.text.toString().replaceAll("(?U)\\s+", " ").strip();
    }

    private static final class Collector extends AbstractVisitor {
        private final StringBuilder text = new StringBuilder();

        private void space() {
            if (text.length() > 0 && text.charAt(text.length() - 1) != ' ') {
                text.append(' ');
            }
        }

        @Override
        public void visit(Text node) {
            text.append(node.getLiteral());
        }

        @Override
        public void visit(Code node) {
            space();
            text.append(node.getLiteral());
            space();
        }

        @Override
        public void visit(FencedCodeBlock node) {
            space();
            text.append(node.getLiteral());
            space();
        }

        @Override
        public void visit(IndentedCodeBlock node) {
            space();
            text.append(node.getLiteral());
            space();
        }

        @Override
        public void visit(SoftLineBreak node) {
            space();
        }

        @Override
        public void visit(HardLineBreak node) {
            space();
        }

        @Override
        public void visit(Paragraph node) {
            space();
            visitChildren(node);
            space();
        }

        @Override
        public void visit(Heading node) {
            space();
            visitChildren(node);
            space();
        }

        @Override
        public void visit(ListItem node) {
            space();
            visitChildren(node);
            space();
        }

        @Override
        public void visit(BlockQuote node) {
            space();
            visitChildren(node);
            space();
        }
    }
}
