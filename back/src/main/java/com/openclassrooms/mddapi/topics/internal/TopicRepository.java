package com.openclassrooms.mddapi.topics.internal;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class TopicRepository {

    private final JdbcClient jdbc;

    TopicRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<TopicSummary> listForAccount(long accountId) {
        return jdbc.sql("""
                        SELECT t.id, t.name, t.description, s.account_id IS NOT NULL AS subscribed
                        FROM mdd_topic t
                        LEFT JOIN mdd_subscription s ON s.topic_id = t.id AND s.account_id = :accountId
                        ORDER BY t.id ASC
                        """)
                .param("accountId", accountId)
                .query((row, rowNumber) -> new TopicSummary(
                        row.getLong("id"),
                        row.getString("name"),
                        row.getString("description"),
                        row.getBoolean("subscribed")))
                .list();
    }
}
