package com.roamcattery.blog.post;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Order(2)
public class DeletedAtMigrator implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public DeletedAtMigrator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer columns = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND table_name = 'post' AND column_name = 'deleted_at'",
                Integer.class);
        if (columns == null || columns == 0) {
            jdbcTemplate.execute("ALTER TABLE post ADD COLUMN deleted_at DATETIME NULL");
        }
    }
}
