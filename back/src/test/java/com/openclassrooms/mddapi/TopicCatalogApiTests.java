package com.openclassrooms.mddapi;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;

import static org.assertj.core.api.Assertions.assertThat;

class TopicCatalogApiTests extends SessionHttpFixture {
    private final List<Long> topics = new ArrayList<>();
    private final Map<Long, Long> subscriptions = new HashMap<>();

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
        subscriptions.put(account, topic);
    }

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

    private long createTopic(String name, String description) {
        long id = new SimpleJdbcInsert(jdbc).withTableName("mdd_topic").usingGeneratedKeyColumns("id")
            .executeAndReturnKey(Map.of("name", name, "description", description)).longValue();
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

    @AfterEach
    void removeOwnedTopics() {
        subscriptions.forEach((account, topic) ->
                jdbc.update("DELETE FROM mdd_subscription WHERE account_id = ? AND topic_id = ?", account, topic));
        for (long id : topics) {
            jdbc.update("DELETE FROM mdd_topic WHERE id = ?", id);
        }
    }
}
