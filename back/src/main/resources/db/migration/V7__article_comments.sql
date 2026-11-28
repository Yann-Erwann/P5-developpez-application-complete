CREATE TABLE mdd_comment (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    article_id BIGINT NOT NULL,
    author_id BIGINT NOT NULL,
    body TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT (UTC_TIMESTAMP(6)),
    INDEX ix_comment_article_date (article_id, created_at, id),
    CONSTRAINT fk_comment_article FOREIGN KEY (article_id) REFERENCES mdd_article (id),
    CONSTRAINT fk_comment_author FOREIGN KEY (author_id) REFERENCES mdd_account (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
