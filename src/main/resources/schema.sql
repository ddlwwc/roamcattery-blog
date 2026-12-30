CREATE TABLE IF NOT EXISTS post (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    title VARCHAR(255) NOT NULL,
    summary VARCHAR(500) DEFAULT NULL,
    content_md LONGTEXT NOT NULL,
    content_text LONGTEXT,
    word_count INT NOT NULL DEFAULT 0,
    kind VARCHAR(16) NOT NULL DEFAULT 'MARKDOWN',
    file_path VARCHAR(500) DEFAULT NULL,
    source_path VARCHAR(500) DEFAULT NULL,
    dir_path VARCHAR(500) NOT NULL DEFAULT '',
    draft TINYINT(1) NOT NULL DEFAULT 0,
    published_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    scheduled_at DATETIME DEFAULT NULL,
    deleted_at DATETIME DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_post_source (source_path),
    KEY idx_post_list (draft, published_at DESC, id DESC),
    KEY idx_post_public_list (deleted_at, draft, published_at DESC, id DESC),
    KEY idx_post_admin_list (deleted_at, published_at DESC, id DESC),
    KEY idx_post_due (draft, deleted_at, scheduled_at),
    KEY idx_post_dir (dir_path)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS site_setting (
    k VARCHAR(64) NOT NULL,
    v VARCHAR(1024) NOT NULL,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (k)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS directory (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    path VARCHAR(500) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_directory_path (path)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS tag (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    name VARCHAR(30) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tag_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS post_tag (
    post_id BIGINT UNSIGNED NOT NULL,
    tag_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (post_id, tag_id),
    KEY idx_post_tag_tag (tag_id),
    CONSTRAINT fk_post_tag_post FOREIGN KEY (post_id) REFERENCES post (id) ON DELETE CASCADE,
    CONSTRAINT fk_post_tag_tag FOREIGN KEY (tag_id) REFERENCES tag (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS sync_task (
    seq BIGINT UNSIGNED NOT NULL AUTO_INCREMENT UNIQUE,
    id VARCHAR(32) NOT NULL,
    repo VARCHAR(255) NOT NULL,
    branch VARCHAR(100) NOT NULL,
    repo_path VARCHAR(500) NOT NULL DEFAULT '',
    trigger_type VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    status VARCHAR(24) NOT NULL,
    total INT NOT NULL DEFAULT 0,
    processed INT NOT NULL DEFAULT 0,
    created_count INT NOT NULL DEFAULT 0,
    updated_count INT NOT NULL DEFAULT 0,
    failed_count INT NOT NULL DEFAULT 0,
    errors LONGTEXT,
    errors_truncated TINYINT(1) NOT NULL DEFAULT 0,
    message VARCHAR(500) NOT NULL DEFAULT '',
    started_at DATETIME NOT NULL,
    finished_at DATETIME DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_sync_task_started (started_at DESC, seq DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
