package com.openclassrooms.mddapi.topics.internal;

import java.sql.Types;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class TopicRepository {

    private final JdbcClient jdbc;

    TopicRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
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
