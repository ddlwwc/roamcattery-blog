package com.roamcattery.blog.post;

import com.roamcattery.blog.render.MarkdownText;
import java.util.List;
import java.util.Map;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Order(1)
public class ContentTextMigrator implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public ContentTextMigrator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer columns = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND table_name = 'post' AND column_name = 'content_text'",
                Integer.class);
        if (columns == null || columns == 0) {
            jdbcTemplate.execute("ALTER TABLE post ADD COLUMN content_text LONGTEXT");
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, content_md FROM post WHERE content_text IS NULL");
        for (Map<String, Object> row : rows) {
            long id = ((Number) row.get("id")).longValue();
            String markdown = row.get("content_md") == null ? "" : row.get("content_md").toString();
            jdbcTemplate.update("UPDATE post SET content_text = ? WHERE id = ?",
                    MarkdownText.toPlainText(markdown), id);
        }
    }
}
