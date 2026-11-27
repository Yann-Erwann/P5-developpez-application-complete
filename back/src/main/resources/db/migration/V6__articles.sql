CREATE TABLE mdd_article (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    topic_id BIGINT NOT NULL,
    author_id BIGINT NOT NULL,
    title VARCHAR(255) NOT NULL,
    body TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT (UTC_TIMESTAMP(6)),
    INDEX ix_article_topic_date (topic_id, created_at, id),
    CONSTRAINT fk_article_topic FOREIGN KEY (topic_id) REFERENCES mdd_topic (id),
    CONSTRAINT fk_article_author FOREIGN KEY (author_id) REFERENCES mdd_account (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
