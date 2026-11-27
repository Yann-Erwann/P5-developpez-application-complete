package com.openclassrooms.mddapi.topics.internal;

import java.sql.Types;
import java.util.List;

import com.openclassrooms.mddapi.topics.FollowedTopics;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class TopicRepository implements FollowedTopics {

    private final JdbcClient jdbc;

    TopicRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Long> idsForAccount(long accountId) {
        return jdbc.sql("SELECT topic_id FROM mdd_subscription WHERE account_id = ?")
                .param(accountId).query(Long.class).list();
    }

    boolean lockExistingTopic(long topicId) {
        return jdbc.sql("SELECT id FROM mdd_topic WHERE id = ? FOR SHARE")
                .param(topicId).query(Long.class).optional().isPresent();
    }

    void subscribe(long accountId, long topicId) {
        jdbc.sql("""
                INSERT INTO mdd_subscription (account_id, topic_id) VALUES (:account, :topic)
                ON DUPLICATE KEY UPDATE topic_id = :topic
                """)
            .param("account", accountId).param("topic", topicId).update();
    }

    void unsubscribe(long accountId, long topicId) {
        jdbc.sql("DELETE FROM mdd_subscription WHERE account_id = ? AND topic_id = ?")
                .param(accountId).param(topicId).update();
    }

    List<TopicSummary> listForAccount(long accountId, Boolean subscribed) {
        return jdbc.sql("""
                        SELECT t.id, t.name, t.description, s.account_id IS NOT NULL AS subscribed
                        FROM mdd_topic t
                        LEFT JOIN mdd_subscription s ON s.topic_id = t.id AND s.account_id = :accountId
                        WHERE :subscribed IS NULL OR (s.account_id IS NOT NULL) = :subscribed
                        ORDER BY t.id ASC
                        """)
                .param("accountId", accountId)
                .param("subscribed", subscribed, Types.BOOLEAN)
                .query((row, rowNumber) -> new TopicSummary(
                        row.getLong("id"),
                        row.getString("name"),
                        row.getString("description"),
                        row.getBoolean("subscribed")))
                .list();
    }
}
