package com.roamcattery.blog.post;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Order(2)
public class SyncTaskSchemaMigrator implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public SyncTaskSchemaMigrator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer columns = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND table_name = 'sync_task' AND column_name = 'seq'",
                Integer.class);
        if (columns == null || columns == 0) {
            jdbcTemplate.execute("ALTER TABLE sync_task ADD COLUMN seq BIGINT UNSIGNED NOT NULL AUTO_INCREMENT UNIQUE FIRST");
        }
    }
}
