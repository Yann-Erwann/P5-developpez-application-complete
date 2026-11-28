package com.openclassrooms.mddapi;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import static org.assertj.core.api.Assertions.assertThat;

class ArticleApiTests extends SessionHttpFixture {
    private long topicId;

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
        var comments = json.readTree(call("GET", location, a.cookie(), null, null).body()).required("comments");
        assertThat(comments.findValuesAsText("body")).containsExactly("Premier", "Suivant");
        assertThat(comments.get(0).at("/author/username").asText()).isEqualTo(reader.username());
        assertThat(comments.get(0).required("createdAt").asText()).isEqualTo("2026-11-01T12:00:00Z");
        assertProblem(call("GET", location, null, null, null), 401);
    }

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

    private String draft(Object topic, Object title, String body) throws Exception {
        return json.writeValueAsString(Map.of("topicId", topic, "title", title, "body", body));
    }

    private void createTopic() {
        topicId = new SimpleJdbcInsert(jdbc).withTableName("mdd_topic").usingColumns("name", "description")
                .usingGeneratedKeyColumns("id").executeAndReturnKey(Map.of("name", "Test", "description", "Test")).longValue();
    }

    @AfterEach
    void removePublications() {
        jdbc.update("DELETE c FROM mdd_comment c JOIN mdd_article a ON c.article_id = a.id WHERE a.topic_id = ?", topicId);
        jdbc.update("DELETE FROM mdd_article WHERE topic_id = ?", topicId);
        jdbc.update("DELETE FROM mdd_topic WHERE id = ?", topicId);
    }
}
