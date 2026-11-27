CREATE TABLE mdd_topic (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE mdd_subscription (
    account_id BIGINT NOT NULL,
    topic_id BIGINT NOT NULL,
    PRIMARY KEY (account_id, topic_id),
    CONSTRAINT fk_subscription_account FOREIGN KEY (account_id) REFERENCES mdd_account (id),
    CONSTRAINT fk_subscription_topic FOREIGN KEY (topic_id) REFERENCES mdd_topic (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
