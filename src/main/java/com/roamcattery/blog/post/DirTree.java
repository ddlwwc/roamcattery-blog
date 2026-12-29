package com.roamcattery.blog.post;

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class DirTree {

    private DirTree() {
    }

    public static List<DirNode> flatten(Map<String, Integer> directCounts) {
        Map<String, Node> nodes = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : directCounts.entrySet()) {
            String dir = entry.getKey();
            if (dir == null || dir.isBlank()) {
                continue;
            }
            String prefix = "";
            for (String part : dir.split("/")) {
                if (part.isBlank()) {
                    continue;
                }
                prefix = prefix.isEmpty() ? part : prefix + "/" + part;
                nodes.computeIfAbsent(prefix, key -> new Node(part, key));
            }
            nodes.get(prefix).direct += entry.getValue();
        }

        List<Node> roots = new ArrayList<>();
        for (Node node : nodes.values()) {
            int slash = node.path.lastIndexOf('/');
            if (slash < 0) {
                roots.add(node);
            } else {
                Node parent = nodes.get(node.path.substring(0, slash));
                if (parent != null) {
                    parent.children.add(node);
                }
            }
        }

        Collator collator = Collator.getInstance(Locale.CHINA);
        roots.sort((a, b) -> collator.compare(a.name, b.name));
        List<DirNode> result = new ArrayList<>();
        for (Node root : roots) {
            collect(root, 0, collator, result);
        }
        return result;
    }

    private static void collect(Node node, int depth, Collator collator, List<DirNode> out) {
        out.add(new DirNode(node.name, node.path, node.total(), depth));
        node.children.sort((a, b) -> collator.compare(a.name, b.name));
        for (Node child : node.children) {
            collect(child, depth + 1, collator, out);
        }
    }

    private static final class Node {
        private final String name;
        private final String path;
        private final List<Node> children = new ArrayList<>();
        private int direct;

        private Node(String name, String path) {
            this.name = name;
            this.path = path;
        }

        private int total() {
            int sum = direct;
            for (Node child : children) {
                sum += child.total();
            }
            return sum;
        }
    }
}
