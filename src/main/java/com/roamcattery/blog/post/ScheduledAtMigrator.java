package com.roamcattery.blog.post;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Order(1)
public class ScheduledAtMigrator implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public ScheduledAtMigrator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer columns = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND table_name = 'post' AND column_name = 'scheduled_at'",
                Integer.class);
        if (columns == null || columns == 0) {
            jdbcTemplate.execute("ALTER TABLE post ADD COLUMN scheduled_at DATETIME NULL AFTER published_at");
        }
    }
}
