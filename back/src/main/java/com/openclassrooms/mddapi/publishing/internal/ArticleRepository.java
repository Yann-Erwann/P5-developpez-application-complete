package com.openclassrooms.mddapi.publishing.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

import com.openclassrooms.mddapi.publishing.PublishedArticles;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** Accès SQL aux articles, à leurs résumés pour le fil et aux commentaires associés. */
@Repository
class ArticleRepository implements PublishedArticles {
    private static final String SELECT_COMMENT = """
            SELECT c.id, c.body, c.created_at, c.author_id, u.username
            FROM mdd_comment c JOIN mdd_account u ON u.id = c.author_id
            """;
    private final JdbcClient jdbc;

    /**
     * Raccorde le stockage au client SQL transactionnel.
     * @param jdbc client de la base MDD
     */
    ArticleRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** {@inheritDoc} */
    @Override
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
                        author(row), date(row)))
                .list();
    }

    OptionalLong publish(long authorId, ArticleDraft draft) {
        var key = new GeneratedKeyHolder();
        int inserted = jdbc.sql("""
                INSERT INTO mdd_article (topic_id, author_id, title, body)
                SELECT id, :author, :title, :body FROM mdd_topic WHERE id = :topic
                """).param("author", authorId).param("topic", draft.topicId())
                .param("title", draft.title()).param("body", draft.body()).update(key, "id");
        return inserted == 0 ? OptionalLong.empty() : OptionalLong.of(generatedId(key));
    }

    Optional<ArticleDetail> find(long id, Long afterComment) {
        var article = jdbc.sql("""
                SELECT a.id, a.title, a.body, a.created_at, a.author_id, u.username, a.topic_id, t.name
                FROM mdd_article a JOIN mdd_account u ON u.id = a.author_id
                JOIN mdd_topic t ON t.id = a.topic_id WHERE a.id = ?
                """).param(id).query((row, index) -> new Header(row.getLong("id"),
                        new Topic(row.getLong("topic_id"), row.getString("name")), row.getString("title"),
                        row.getString("body"), author(row), date(row))).optional();
        return article.map(a -> {
            var page = comments(a.id(), afterComment);
            boolean more = page.size() > ArticleDetail.COMMENTS_PER_PAGE;
            var visible = more ? page.subList(0, ArticleDetail.COMMENTS_PER_PAGE) : page;
            return new ArticleDetail(a.id(), a.topic(), a.title(), a.body(), a.author(), a.createdAt(),
                    visible, more ? visible.getLast().id() : null);
        });
    }

    private List<ArticleDetail.Comment> comments(long articleId, Long afterComment) {
        String cursor = afterComment == null ? "" : """
                JOIN mdd_comment anchor ON anchor.id = :after AND anchor.article_id = c.article_id
                    AND (c.created_at > anchor.created_at OR (c.created_at = anchor.created_at AND c.id > anchor.id))
                """;
        var query = jdbc.sql(SELECT_COMMENT + cursor + "WHERE c.article_id = :article ORDER BY c.created_at, c.id LIMIT :limit")
                .param("article", articleId).param("limit", ArticleDetail.COMMENTS_PER_PAGE + 1);
        if (afterComment != null) query = query.param("after", afterComment);
        return query.query(ArticleRepository::comment).list();
    }

    /**
     * Verrouille la ligne du membre puis vérifie s’il a publié au moins {@code maximum}
     * commentaires sur les soixante dernières secondes. Le verrou sérialise les ajouts
     * concurrents du même membre jusqu’à la fin de la transaction.
     * @param authorId identifiant du membre qui demande à commenter
     * @param maximum nombre positif de commentaires autorisés dans la fenêtre
     * @return vrai si le membre a déjà atteint le seuil
     */
    boolean hasReachedMinuteQuota(long authorId, int maximum) {
        jdbc.sql("SELECT id FROM mdd_account WHERE id = ? FOR UPDATE").param(authorId).query(Long.class).single();
        return jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM mdd_comment WHERE author_id = :author
                    AND created_at > UTC_TIMESTAMP(6) - INTERVAL 1 MINUTE LIMIT 1 OFFSET :offset)
                """).param("author", authorId).param("offset", maximum - 1).query(Boolean.class).single();
    }

    Optional<ArticleDetail.Comment> addComment(long articleId, long authorId, String body) {
        var key = new GeneratedKeyHolder();
        int inserted = jdbc.sql("""
                INSERT INTO mdd_comment (article_id, author_id, body)
                SELECT id, :author, :body FROM mdd_article WHERE id = :article
                """).param("article", articleId).param("author", authorId).param("body", body).update(key, "id");
        if (inserted == 0) return Optional.empty();
        return Optional.of(jdbc.sql(SELECT_COMMENT + "WHERE c.id = ?")
                .param(generatedId(key)).query(ArticleRepository::comment).single());
    }

    private static long generatedId(GeneratedKeyHolder key) {
        Number id = key.getKey();
        if (id == null) {
            throw new DataRetrievalFailureException("Publication insert returned no generated id");
        }
        return id.longValue();
    }

    private static ArticleDetail.Comment comment(ResultSet row, int index) throws SQLException {
        return new ArticleDetail.Comment(row.getLong("id"), row.getString("body"), author(row), date(row));
    }

    private static Author author(ResultSet row) throws SQLException {
        return new Author(row.getLong("author_id"), row.getString("username"));
    }

    private static Instant date(ResultSet row) throws SQLException {
        return row.getObject("created_at", LocalDateTime.class).toInstant(ZoneOffset.UTC);
    }

    private record Header(long id, Topic topic, String title, String body, Author author, Instant createdAt) {}
}
