package com.openclassrooms.mddapi.api;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import static org.assertj.core.api.Assertions.assertThat;

/** Exerce le catalogue ainsi que les abonnements propres à chaque membre connecté. */
class TopicCatalogApiTests extends SessionHttpFixture {
    private final List<Long> topics = new ArrayList<>();

    /**
     * Compare les cartes du catalogue pour deux membres qui suivent des thèmes différents.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void listsAllTopicsInIdOrderWithOnlyTheCurrentAccountsSubscriptions() throws Exception {
        assertProblem(call("GET", "/api/topics", null, null, null), 401);
        var alice = account();
        var bob = account();
        var a = authenticate(alice);
        var b = authenticate(bob);

        var empty = call("GET", "/api/topics", a.cookie(), null, null);
        assertThat(empty.statusCode()).isEqualTo(200);
        assertThat(json.readTree(empty.body())).as("Use a dedicated test database with an initially empty catalogue")
            .isEqualTo(json.createArrayNode());

        long first = createTopic("Web", "Interfaces web");
        long second = createTopic("Java", "Langage Java");
        subscribe(alice.id(), first);
        subscribe(bob.id(), second);
        assertTopics(call("GET", "/api/topics", a.cookie(), null, null), List.of(
                topic(first, "Web", "Interfaces web", true), topic(second, "Java", "Langage Java", false)));
        assertTopics(call("GET", "/api/topics?accountId=" + alice.id(), b.cookie(), null, null), List.of(
                topic(first, "Web", "Interfaces web", false), topic(second, "Java", "Langage Java", true)));
    }

    private void subscribe(long account, long topic) {
        jdbc.update("INSERT INTO mdd_subscription (account_id, topic_id) VALUES (?, ?)", account, topic);
    }

    /**
     * Vérifie que le filtre des abonnements utilise le compte de la session, y compris en présence d’un identifiant dans la requête.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void filtersSubscriptionsUsingOnlyTheAuthenticatedAccount() throws Exception {
        String followed = "/api/topics?subscribed=true";
        assertProblem(call("GET", followed, null, null, null), 401);
        var alice = account();
        var bob = account();
        var a = authenticate(alice);
        var b = authenticate(bob);
        long first = createTopic("SQL", "Données");
        long second = createTopic("Java", "Typage");
        assertTopics(call("GET", followed, b.cookie(), null, null), List.of());
        subscribe(alice.id(), second);
        subscribe(bob.id(), first);
        assertTopics(call("GET", followed + "&accountId=" + bob.id(), a.cookie(), null, null),
                List.of(topic(second, "Java", "Typage", true)));
        assertTopics(call("GET", followed, b.cookie(), null, null),
                List.of(topic(first, "SQL", "Données", true)));
        assertTopics(call("GET", "/api/topics?subscribed=false", a.cookie(), null, null),
                List.of(topic(first, "SQL", "Données", false)));
        assertProblem(call("GET", "/api/topics?subscribed=unknown", a.cookie(), null, null), 400);
    }

    /**
     * Rejoue un abonnement concurrent et plusieurs retraits, puis contrôle les abonnements des deux membres.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void repeatedSubscriptionsAndRemovalsAffectOnlyTheCurrentAccountAndTopic() throws Exception {
        var alice = account();
        var a = authenticate(alice);
        var bob = account();
        var b = authenticate(bob);
        long java = createTopic("Java", "Langage Java");
        long sql = createTopic("SQL", "Données");
        subscribe(bob.id(), java);
        subscribe(alice.id(), sql);
        String path = "/api/me/subscriptions/" + java;
        var start = new CountDownLatch(1);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = workers.submit(() -> { start.await(); return call("PUT", path, a.cookie(), a.token(), null); });
            var retry = workers.submit(() -> { start.await(); return call("PUT", path, a.cookie(), a.token(), null); });
            start.countDown();
            for (var response : List.of(first.get(), retry.get())) {
                assertThat(response.statusCode()).isEqualTo(204);
                assertThat(response.body()).isEmpty();
                assertThat(response.headers().firstValue(HttpHeaders.CACHE_CONTROL)).contains("no-store");
            }
        }
        String followed = "/api/topics?subscribed=true";
        var javaCard = topic(java, "Java", "Langage Java", true);
        var sqlCard = topic(sql, "SQL", "Données", true);
        assertTopics(call("GET", followed, a.cookie(), null, null), List.of(javaCard, sqlCard));
        for (int attempt = 0; attempt < 2; attempt++) {
            var response = call("DELETE", path + "?accountId=" + bob.id(), a.cookie(), a.token(), null);
            assertThat(response.statusCode()).isEqualTo(204);
            assertThat(response.body()).isEmpty();
        }
        assertTopics(call("GET", followed, a.cookie(), null, null), List.of(sqlCard));
        assertTopics(call("GET", followed, b.cookie(), null, null), List.of(javaCard));
    }

    /**
     * Vérifie que le serveur rejette les écritures non autorisées et les cibles ou corps invalides avant de modifier les abonnements.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void requiresAnAuthenticatedSessionAndCsrfAndRejectsUnknownTopicsOrUnexpectedBodies() throws Exception {
        var guest = csrf(null);
        var owner = authenticate(account());
        long id = createTopic("Tests", "Recette");
        String path = "/api/me/subscriptions/";
        for (String method : List.of("PUT", "DELETE")) {
            assertProblem(call(method, path + id, guest.cookie(), guest.token(), null), 401);
            assertProblem(call(method, path + id, owner.cookie(), null, null), 403);
            assertProblem(call(method, path + id, owner.cookie(), guest.token(), null), 403);
            assertProblem(call(method, path + id, owner.cookie(), owner.token(), "{}"), 400);
            assertProblem(call(method, path + "unknown", owner.cookie(), owner.token(), null), 400);
            assertProblem(call(method, path + Long.MAX_VALUE, owner.cookie(), owner.token(), null), 404);
        }
        assertTopics(call("GET", "/api/topics?subscribed=true", owner.cookie(), null, null), List.of());
    }

    private long createTopic(String name, String description) {
        long id = insertTopic(name, description);
        topics.add(id);
        return id;
    }

    private Map<String, Object> topic(long id, String name, String description, boolean subscribed) {
        return Map.of("id", id, "name", name, "description", description, "subscribed", subscribed);
    }

    private void assertTopics(HttpResponse<String> response, List<Map<String, Object>> expected) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        assertThat(response.headers().firstValue(HttpHeaders.CONTENT_TYPE).orElseThrow()).startsWith("application/json");
        assertThat(json.readTree(response.body())).isEqualTo(json.readTree(json.writeValueAsString(expected)));
    }

    /** Supprime les abonnements et les thèmes créés par ce scénario. */
    @AfterEach
    void removeOwnedTopics() {
        for (long id : topics) {
            jdbc.update("DELETE FROM mdd_subscription WHERE topic_id = ?", id);
            jdbc.update("DELETE FROM mdd_topic WHERE id = ?", id);
        }
    }
}
