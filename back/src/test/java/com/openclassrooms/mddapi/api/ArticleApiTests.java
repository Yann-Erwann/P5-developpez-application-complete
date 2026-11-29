package com.openclassrooms.mddapi.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/** Exerce la publication et la discussion entre membres sur des articles stockés dans MySQL. */
class ArticleApiTests extends SessionHttpFixture {
    private long topicId;

    /**
     * Publie au nom du membre connecté puis contrôle les données visibles par un autre membre et l’ordre des commentaires.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void publishesWithSessionAuthorAndServerDateAndReadsTheWholeArticle() throws Exception {
        var writer = account();
        var reader = account();
        var a = authenticate(writer);
        var b = authenticate(reader);
        createTopic();
        String title = "😀".repeat(255);
        String body = "Un exemple <em>Java</em>\n" + "é".repeat(300);
        Instant before = Instant.now();
        var created = call("POST", "/api/articles", a.cookie(), a.token(), draft(topicId, title, " " + body + " "));
        assertThat(created.statusCode()).isEqualTo(201);
        long id = json.readTree(created.body()).required("id").longValue();
        String location = "/api/articles/" + id;
        assertThat(created.headers().firstValue("Location")).contains(location);
        var detail = call("GET", location, b.cookie(), null, null);
        assertThat(detail.statusCode()).isEqualTo(200);
        assertThat(detail.headers().firstValue("Cache-Control")).contains("no-store");
        var article = json.readTree(detail.body());
        assertThat(article.required("title").asText()).isEqualTo(title);
        assertThat(article.required("body").asText()).isEqualTo(body);
        assertThat(article.required("topic").required("id").longValue()).isEqualTo(topicId);
        assertThat(article.at("/author/username").asText()).isEqualTo(writer.username());
        assertThat(article.at("/author/id").longValue()).isEqualTo(writer.id());
        assertThat(Instant.parse(article.required("createdAt").asText())).isBetween(before.minusSeconds(1), Instant.now().plusSeconds(1));
        assertThat(article.required("comments").isEmpty()).isTrue();

        var second = call("POST", "/api/articles", a.cookie(), a.token(), draft(topicId, "Autre", "Texte"));
        long otherArticle = json.readTree(second.body()).required("id").longValue();
        for (var text : List.of("Premier", "Suivant", "Autre discussion")) {
            jdbc.update("INSERT INTO mdd_comment(article_id, author_id, body, created_at) VALUES (?, ?, ?, '2026-11-01 12:00:00')",
                    text.equals("Autre discussion") ? otherArticle : id, reader.id(), text);
        }
        jdbc.update("UPDATE mdd_account SET username = ? WHERE id = ?", "alice" + Character.toString(0x202E), reader.id());
        var comments = json.readTree(call("GET", location, a.cookie(), null, null).body()).required("comments");
        assertThat(comments.findValuesAsText("body")).containsExactly("Premier", "Suivant");
        assertThat(comments.get(0).at("/author/username").asText()).isEqualTo("alice�");
        assertThat(comments.get(0).required("createdAt").asText()).isEqualTo("2026-11-01T12:00:00Z");
        assertProblem(call("GET", location, null, null, null), 401);
    }

    /**
     * Vérifie les refus de publication et contrôle en base qu’aucun article invalide n’a été créé.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void rejectsInvalidPublicationsAndMissingResources() throws Exception {
        var session = authenticate(account());
        var guest = csrf(null);
        createTopic();
        String valid = draft(topicId, "Titre", "Texte");
        assertProblem(call("POST", "/api/articles", session.cookie(), null, valid), 403);
        assertProblem(call("POST", "/api/articles", guest.cookie(), guest.token(), valid), 401);
        for (String invalid : List.of(draft(topicId, " ", "texte"), draft(topicId, "titre", " "),
                draft(topicId, "a".repeat(256), "texte"), draft(topicId, "titre", "x".repeat(10_001)),
                draft(0, "Titre", "Texte"), "{}", valid.replace("}", ",\"authorId\":1}"),
                valid.replace("}", ",\"createdAt\":\"2000-01-01\"}"), valid.replace("}", ",\"title\":\"bis\"}"),
                valid + " {}", draft(topicId, 42, "texte"), draft("1", "titre", "texte"))) {
            assertProblem(call("POST", "/api/articles", session.cookie(), session.token(), invalid), 400);
        }
        assertProblem(call("POST", "/api/articles", session.cookie(), session.token(), " ".repeat(131073)), 413);
        assertProblem(call("POST", "/api/articles", session.cookie(), session.token(), null), 415);
        assertProblem(call("POST", "/api/articles", session.cookie(), session.token(), draft(Long.MAX_VALUE, "A", "B")), 404);
        assertProblem(call("GET", "/api/articles/" + Long.MAX_VALUE, session.cookie(), null, null), 404);
        assertProblem(call("GET", "/api/articles/invalide", session.cookie(), null, null), 400);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM mdd_article WHERE topic_id = ?", Integer.class, topicId)).isZero();
    }

    /**
     * Ajoute deux commentaires pour vérifier l’attribution de l’auteur, la date du serveur et le rattachement à l’article.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void savesCommentsFromTwoMembersOnTheSelectedArticleWithTheServerDate() throws Exception {
        var writer = account();
        var commenter = account();
        var a = authenticate(writer);
        var b = authenticate(commenter);
        createTopic();
        String first = publish(a);
        String second = publish(a);
        Instant before = Instant.now();
        String text = "😀".repeat(10_000);
        var created = call("POST", first + "/comments", b.cookie(), b.token(),
                json.writeValueAsString(Map.of("body", "  " + text + "\n")));
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.headers().firstValue("Cache-Control")).contains("no-store");
        var comment = json.readTree(created.body());
        assertThat(comment.required("id").asLong()).isPositive();
        assertThat(comment.required("body").asText()).isEqualTo(text);
        assertThat(comment.at("/author/id").asLong()).isEqualTo(commenter.id());
        assertThat(comment.at("/author/username").asText()).isEqualTo(commenter.username());
        assertThat(comment.required("author").has("email")).isFalse();
        assertThat(Instant.parse(comment.required("createdAt").asText())).isBetween(before.minusSeconds(1), Instant.now().plusSeconds(1));
        var next = call("POST", first + "/comments", a.cookie(), a.token(), "{\"body\":\"À mon tour\"}");
        assertThat(next.statusCode()).isEqualTo(201);
        var reloaded = json.readTree(call("GET", first, a.cookie(), null, null).body()).required("comments");
        assertThat(reloaded).hasSize(2);
        assertThat(reloaded.get(0)).isEqualTo(comment);
        assertThat(reloaded.get(1)).isEqualTo(json.readTree(next.body()));
        assertThat(json.readTree(call("GET", second, b.cookie(), null, null).body()).required("comments")).isEmpty();
    }

    /**
     * Vérifie que les refus liés à la session, au jeton ou au contenu laissent la discussion vide.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void rejectsAnonymousUnprotectedNestedAndMalformedCommentsWithoutInsertingRows() throws Exception {
        var a = authenticate(account());
        var guest = csrf(null);
        createTopic();
        String article = publish(a);
        String endpoint = article + "/comments";
        String valid = "{\"body\":\"Texte\"}";
        assertProblem(call("POST", endpoint, guest.cookie(), guest.token(), valid), 401);
        assertProblem(call("POST", endpoint, a.cookie(), null, valid), 403);
        for (String invalid : List.of("{}", "{\"body\":4}", "{\"body\":\"  \\n\"}", "{\"body\":null}",
                "{\"body\":\"x\",\"parentId\":1}", "{\"body\":\"x\",\"articleId\":2}",
                "{\"body\":\"x\",\"authorId\":4}", "{\"body\":\"x\",\"createdAt\":\"2001-01-01\"}",
                "{\"body\":\"x\",\"body\":\"y\"}", valid + " {}", json.writeValueAsString(Map.of("body", "a".repeat(10_001))))) {
            assertProblem(call("POST", endpoint, a.cookie(), a.token(), invalid), 400);
        }
        assertProblem(call("POST", endpoint, a.cookie(), a.token(), " ".repeat(131073)), 413);
        assertProblem(call("POST", endpoint, a.cookie(), a.token(), null), 415);
        assertProblem(call("POST", "/api/articles/" + Long.MAX_VALUE + "/comments", a.cookie(), a.token(), valid), 404);
        assertThat(json.readTree(call("GET", article, a.cookie(), null, null).body()).required("comments")).isEmpty();
    }

    /**
     * Vérifie le curseur pour des commentaires simultanés et la concurrence sur la dernière place du quota.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void limitsCommentWritesAndPagesAnExistingDiscussionWithTiedDates() throws Exception {
        var author = account();
        var session = authenticate(author);
        createTopic();
        String article = publish(session);
        long articleId = Long.parseLong(article.substring(article.lastIndexOf('/') + 1));
        for (int n = 0; n < 21; n++) {
            jdbc.update("INSERT INTO mdd_comment(article_id, author_id, body, created_at) VALUES (?, ?, ?, '2026-01-01')",
                    articleId, author.id(), "comment-" + n);
        }
        var page = json.readTree(call("GET", article, session.cookie(), null, null).body());
        assertThat(page.required("comments")).hasSize(20);
        long cursor = page.required("nextCommentCursor").longValue();
        var last = json.readTree(call("GET", article + "?afterComment=" + cursor, session.cookie(), null, null).body());
        assertThat(last.required("comments").findValuesAsText("body")).containsExactly("comment-20");
        assertThat(last.required("nextCommentCursor").isNull()).isTrue();

        for (int n = 0; n < 9; n++) {
            assertThat(call("POST", article + "/comments", session.cookie(), session.token(), "{\"body\":\"OK\"}").statusCode())
                    .isEqualTo(201);
        }
        var start = new CountDownLatch(1);
        Callable<Integer> publish = () -> {
            start.await();
            return call("POST", article + "/comments", session.cookie(), session.token(), "{\"body\":\"OK\"}").statusCode();
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(publish);
            var second = pool.submit(publish);
            start.countDown();
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(201, 429);
        }
        var limited = call("POST", article + "/comments", session.cookie(), session.token(), "{\"body\":\"OK\"}");
        assertProblem(limited, 429);
        assertThat(limited.headers().firstValue("Retry-After")).contains("60");
    }

    private String publish(Session session) throws Exception {
        var response = call("POST", "/api/articles", session.cookie(), session.token(), draft(topicId, "Un article", "Contenu"));
        assertThat(response.statusCode()).isEqualTo(201);
        return response.headers().firstValue("Location").orElseThrow();
    }

    private String draft(Object topic, Object title, String body) throws Exception {
        return json.writeValueAsString(Map.of("topicId", topic, "title", title, "body", body));
    }

    private void createTopic() {
        topicId = insertTopic("Test", "Test");
    }

    /** Supprime les commentaires et articles du thème de recette avant de retirer ce thème. */
    @AfterEach
    void removePublications() {
        jdbc.update("DELETE c FROM mdd_comment c JOIN mdd_article a ON c.article_id = a.id WHERE a.topic_id = ?", topicId);
        jdbc.update("DELETE FROM mdd_article WHERE topic_id = ?", topicId);
        jdbc.update("DELETE FROM mdd_topic WHERE id = ?", topicId);
    }
}
