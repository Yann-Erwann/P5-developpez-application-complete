package com.openclassrooms.mddapi.publishing;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import com.openclassrooms.mddapi.identity.PublicUsername;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PublishedArticles {

    public record Topic(long id, String name) {}
    public record Author(long id, String username) {
        public Author {
            username = PublicUsername.forDisplay(username);
        }
    }
    public record Summary(long id, String title, String excerpt, Topic topic, Author author, Instant createdAt) {}

    private final JdbcClient jdbc;

    PublishedArticles(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Summary> forTopics(List<Long> topicIds, boolean oldestFirst, long offset, int limit) {
        if (topicIds.isEmpty()) {
            return List.of();
        }
        String sort = oldestFirst ? "a.created_at ASC, a.id ASC" : "a.created_at DESC, a.id DESC";
        return jdbc.sql("""
                SELECT a.id, a.title, LEFT(a.body, 240) AS excerpt, a.created_at,
                       t.id AS topic_id, t.name, u.id AS author_id, u.username
                FROM mdd_article a
                JOIN mdd_topic t ON t.id = a.topic_id
                JOIN mdd_account u ON u.id = a.author_id
                WHERE a.topic_id IN (:topics)
                """ + "ORDER BY " + sort + " LIMIT :limit OFFSET :offset")
                .param("topics", topicIds).param("limit", limit).param("offset", offset)
                .query((row, index) -> new Summary(row.getLong("id"), row.getString("title"), row.getString("excerpt"),
                        new Topic(row.getLong("topic_id"), row.getString("name")),
                        new Author(row.getLong("author_id"), row.getString("username")),
                        row.getObject("created_at", LocalDateTime.class).toInstant(ZoneOffset.UTC)))
                .list();
    }
}
