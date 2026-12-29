package com.roamcattery.blog.post;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DirTreeTest {

    @Test
    void flattensDirectoriesWithCountsAndDepth() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("posts/java/spring", 2);
        counts.put("posts/db", 1);
        counts.put("posts/java", 1);

        List<DirNode> nodes = DirTree.flatten(counts);

        assertEquals("posts", nodes.get(0).getPath());
        assertEquals(0, nodes.get(0).getDepth());
        assertEquals(4, nodes.get(0).getTotalCount());
        assertEquals("posts/db", nodes.get(1).getPath());
        assertEquals(1, nodes.get(1).getDepth());
        assertEquals(1, nodes.get(1).getTotalCount());
        assertEquals("posts/java", nodes.get(2).getPath());
        assertEquals(1, nodes.get(2).getDepth());
        assertEquals(3, nodes.get(2).getTotalCount());
        assertEquals("posts/java/spring", nodes.get(3).getPath());
        assertEquals(2, nodes.get(3).getDepth());
        assertEquals(2, nodes.get(3).getTotalCount());
        assertTrue(nodes.stream().allMatch(n -> n.getTotalCount() > 0));
    }
}
