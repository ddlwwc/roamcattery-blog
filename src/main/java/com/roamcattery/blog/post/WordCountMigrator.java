package com.roamcattery.blog.post;

import java.util.List;
import java.util.Map;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 升级旧库时补充 post.word_count，并从已有 content_text 回填字数，
 * 让公开列表/搜索无需再读取 LONGTEXT 字段 content_text。
 */
@Component
@Order(4)
public class WordCountMigrator implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public WordCountMigrator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer columns = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND table_name = 'post' AND column_name = 'word_count'",
                Integer.class);
        if (columns == null || columns == 0) {
            jdbcTemplate.execute("ALTER TABLE post ADD COLUMN word_count INT NOT NULL DEFAULT 0 AFTER content_text");
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, content_text FROM post WHERE word_count = 0 AND content_text IS NOT NULL AND content_text <> ''");
        for (Map<String, Object> row : rows) {
            long id = ((Number) row.get("id")).longValue();
            String text = row.get("content_text") == null ? "" : row.get("content_text").toString();
            jdbcTemplate.update("UPDATE post SET word_count = ? WHERE id = ?", Post.countWords(text), id);
        }
    }
}
