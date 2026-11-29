package com.openclassrooms.mddapi.api;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Relie les abonnements en base au contenu et à l’ordre des pages renvoyées par le fil. */
class FeedApiTests extends SessionHttpFixture {
    private final List<Long> topics = new ArrayList<>();

    /**
     * Compare les fils de deux membres et vérifie que deux articles de même date se paginent dans les deux sens.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void personalizesTheFeedAndPagesBothOrdersAcrossEqualDates() throws Exception {
        var alice = account();
        var bob = account();
        var a = authenticate(alice);
        var b = authenticate(bob);
        long java = topic("Java");
        long web = topic("Web");
        long other = topic("Autre");
        follow(alice.id(), java);
        follow(alice.id(), web);
        follow(bob.id(), other);
        article(java, bob, "Premier", "2026-10-02 12:30:00");
        article(java, bob, "Deuxième", "2026-11-01 12:30:00");
        article(web, alice, "Troisième", "2026-11-01 12:30:00");
        article(other, alice, "Hors fil", "2026-11-02 12:30:00");

        var defaultPage = page(a, "");
        assertThat(defaultPage.required("size").asInt()).isEqualTo(20);
        assertThat(defaultPage.required("page").asInt()).isZero();
        assertThat(defaultPage.required("hasNext").asBoolean()).isFalse();
        assertTitles(defaultPage, "Troisième", "Deuxième", "Premier");
        var latest = defaultPage.required("items").get(0);
        assertThat(latest.required("topic").required("id").asLong()).isEqualTo(web);
        assertThat(latest.required("topic").required("name").asText()).isEqualTo("Web");
        assertThat(latest.required("author").required("id").asLong()).isEqualTo(alice.id());
        assertThat(latest.required("author").required("username").asText()).isEqualTo(alice.username());
        assertThat(latest.required("excerpt").asText()).isEqualTo("é".repeat(240));
        assertThat(latest.required("createdAt").asText()).isEqualTo("2026-11-01T12:30:00Z");

        var first = page(a, "?order=asc&size=2");
        assertTitles(first, "Premier", "Deuxième");
        assertThat(first.required("hasNext").asBoolean()).isTrue();
        var last = page(a, "?order=asc&size=2&page=1");
        assertTitles(last, "Troisième");
        assertThat(last.required("hasNext").asBoolean()).isFalse();
        assertTitles(page(a, "?size=2&page=1"), "Premier");
        assertTitles(page(b, "?accountId=" + alice.id()), "Hors fil");
        jdbc.update("DELETE FROM mdd_subscription WHERE account_id = ?", bob.id());
        assertTitles(page(b, ""));
    }

    /**
     * Contrôle les réponses du fil pour un visiteur et pour des paramètres de tri ou de pagination invalides.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void rejectsInvalidPagingAndRequiresASession() throws Exception {
        assertProblem(call("GET", "/api/feed", null, null, null), 401);
        var a = authenticate(account());
        for (String query : List.of("order=newest", "page=-1", "page=x", "page=100", "page=2147483647", "size=0", "size=51", "size=x")) {
            assertProblem(call("GET", "/api/feed?" + query, a.cookie(), null, null), 400);
        }
    }

    private void assertTitles(JsonNode page, String... titles) {
        assertThat(page.required("items").findValuesAsText("title")).containsExactly(titles);
    }

    private JsonNode page(Session session, String query) throws Exception {
        var response = call("GET", "/api/feed" + query, session.cookie(), null, null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        return json.readTree(response.body());
    }

    private long topic(String name) {
        long id = insertTopic(name, name);
        topics.add(id);
        return id;
    }

    private void follow(long account, long topic) {
        jdbc.update("INSERT INTO mdd_subscription(account_id, topic_id) VALUES (?, ?)", account, topic);
    }

    private void article(long topic, Account author, String title, String date) {
        jdbc.update("INSERT INTO mdd_article(topic_id, author_id, title, body, created_at) VALUES (?, ?, ?, ?, ?)",
                topic, author.id(), title, "é".repeat(245), date);
    }

    /** Retire les articles, abonnements et thèmes préparés pour la lecture du fil. */
    @AfterEach
    void removeTestTopics() {
        for (long topic : topics) {
            jdbc.update("DELETE FROM mdd_article WHERE topic_id = ?", topic);
            jdbc.update("DELETE FROM mdd_subscription WHERE topic_id = ?", topic);
            jdbc.update("DELETE FROM mdd_topic WHERE id = ?", topic);
        }
    }
}
