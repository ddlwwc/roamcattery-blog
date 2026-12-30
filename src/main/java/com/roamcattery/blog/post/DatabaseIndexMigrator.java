package com.roamcattery.blog.post;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 为升级上来的旧库补齐列表/定时发布/目录筛选所需索引；新库由 schema.sql 直接创建。
 */
@Component
@Order(3)
public class DatabaseIndexMigrator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseIndexMigrator.class);

    private record IndexDefinition(String table, String name, String columns) {
    }

    private static final List<IndexDefinition> INDEXES = List.of(
            new IndexDefinition("post", "idx_post_public_list",
                    "deleted_at, draft, published_at DESC, id DESC"),
            new IndexDefinition("post", "idx_post_admin_list",
                    "deleted_at, published_at DESC, id DESC"),
            new IndexDefinition("post", "idx_post_due",
                    "draft, deleted_at, scheduled_at"),
            new IndexDefinition("post", "idx_post_dir", "dir_path")
    );

    private final JdbcTemplate jdbcTemplate;

    public DatabaseIndexMigrator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        for (IndexDefinition index : INDEXES) {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.statistics "
                            + "WHERE table_schema = DATABASE() AND table_name = ? AND index_name = ?",
                    Integer.class, index.table(), index.name());
            if (count != null && count > 0) {
                continue;
            }
            try {
                jdbcTemplate.execute("CREATE INDEX " + index.name() + " ON " + index.table()
                        + " (" + index.columns() + ")");
                log.info("Created missing index {} on {}", index.name(), index.table());
            } catch (DataAccessException e) {
                log.warn("Could not create index {} on {}: {}", index.name(), index.table(), e.getMessage());
            }
        }
    }
}
