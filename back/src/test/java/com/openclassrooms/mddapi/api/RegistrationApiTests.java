package com.openclassrooms.mddapi.api;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;

import static org.assertj.core.api.Assertions.assertThat;

/** Vérifie le contrat d’inscription et l’unicité des identifiants utilisables à la connexion. */
class RegistrationApiTests extends SessionHttpFixture {
    private static final String PASSWORD = " MotDePasse١✨ ";

    /**
     * Contrôle le hachage en base après inscription puis la connexion explicite par nom et par e-mail.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void createsAnAccountWithAHashAndLeavesTheSessionAnonymousUntilLogin() throws Exception {
        var session = csrf(null);
        var username = "Dev@" + UUID.randomUUID();
        var email = "member-" + UUID.randomUUID() + "@example.test";
        String body = form("\u00A0" + username + "\uFEFF", " " + email + "\u202F", PASSWORD);
        var created = register(session, body);
        assertThat(created.statusCode()).isEqualTo(201);
        var result = json.readTree(created.body());
        long id = result.required("id").longValue();
        trackCreatedAccount(id);
        assertThat(result.size()).isEqualTo(2);
        assertThat(result.required("username").textValue()).isEqualTo(username);
        assertThat(created.headers().firstValue(HttpHeaders.CACHE_CONTROL).orElseThrow()).contains("no-store");
        assertThat(jdbc.queryForObject("SELECT password_hash FROM mdd_account WHERE id = ?", String.class, id))
                .startsWith("$argon2id$");
        assertProblem(call("GET", "/api/topics", session.cookie(), null, null), 401);
        assertThat(login(session.cookie(), session.token(), username.toUpperCase(Locale.ROOT), PASSWORD).statusCode())
                .isEqualTo(204);
        var fresh = csrf(null);
        assertThat(login(fresh.cookie(), fresh.token(), email.toUpperCase(Locale.ROOT), PASSWORD).statusCode())
                .isEqualTo(204);
    }

    /**
     * Soumet un mot de passe qui omet au moins une des conditions d’inscription.
     *
     * @param password exemple qui enfreint la politique de mot de passe
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @ParameterizedTest
    @ValueSource(strings = {"aA1!", "lowercase1!", "UPPERCASE1!", "NoDigits!", "NoSymbol123", "Space 123"})
    void rejectsEachMissingPasswordRequirement(String password) throws Exception {
        var session = csrf(null);
        assertProblem(register(session, form("unchecked", "unchecked@example.test", password)), 400);
    }

    /**
     * Distingue les erreurs de contenu, de taille et de type de média lors d’une inscription.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void rejectsInvalidFieldsMalformedObjectsOversizedBodiesAndUnsupportedMedia() throws Exception {
        var session = csrf(null);
        for (var body : List.of(
                form(" ", "user@example.test", PASSWORD), form("a".repeat(65), "user@example.test", PASSWORD),
                form("alice" + Character.toString(0x202E), "user@example.test", PASSWORD),
                form("ad\nmin", "user@example.test", PASSWORD), form("user", "user@-host", PASSWORD),
                form("user", "a..b@example.test", PASSWORD), form("user", "x".repeat(65) + "@host", PASSWORD),
                form("user", "user@example.test", PASSWORD + "1".repeat(1024)),
                "{}", "[]", "{malformed", "{\"email\":3,\"username\":\"user\",\"password\":true}",
                "{\"email\":\"a@x\",\"username\":\"user\",\"password\":\"Example1!\",\"role\":\"admin\"}",
                "{\"email\":\"a@x\",\"email\":\"b@x\",\"username\":\"user\",\"password\":\"Example1!\"}",
                form("user", "a@x", PASSWORD) + "{}")) {
            assertProblem(register(session, body), 400);
        }
        assertProblem(register(session, "x".repeat(8193)), 413);
        var plain = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/users"))
                .header(HttpHeaders.COOKIE, session.cookie()).header("X-CSRF-TOKEN", session.token())
                .header(HttpHeaders.CONTENT_TYPE, "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        assertProblem(send(plain), 415);
    }

    /**
     * Vérifie la liaison du jeton CSRF à la session et la confidentialité des conflits avec un compte existant.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void requiresTheCsrfHeaderOfTheSameSessionAndRejectsLegacyIdentifierConflicts() throws Exception {
        var existing = account();
        var session = csrf(null);
        var other = csrf(null);
        var candidate = UUID.randomUUID() + "@example.test";
        var body = form(existing.email().toUpperCase(Locale.ROOT), candidate, PASSWORD);
        assertProblem(call("POST", "/api/users", session.cookie(), null, body), 403);
        assertProblem(call("POST", "/api/users", session.cookie(), other.token(), body), 403);
        for (var conflict : List.of(body, form("new-user", existing.email(), PASSWORD),
                form(existing.username(), candidate, PASSWORD))) {
            var response = register(session, conflict);
            assertProblem(response, 409);
            assertThat(response.headers().firstValue(HttpHeaders.CACHE_CONTROL).orElseThrow()).contains("no-store");
            assertThat(response.body()).doesNotContain(existing.username(), existing.email(), PASSWORD);
        }
    }

    /**
     * Soumet la même valeur en parallèle comme nom et comme e-mail et vérifie qu’une seule inscription aboutit.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void concurrentCrossFieldClaimsCreateOnlyOneAccount() throws Exception {
        var first = csrf(null);
        var second = csrf(null);
        String shared = UUID.randomUUID() + "@example.test";
        String a = form(shared.toUpperCase(Locale.ROOT), UUID.randomUUID() + "@example.test", PASSWORD);
        String b = form(UUID.randomUUID().toString(), shared, PASSWORD);
        var start = new CountDownLatch(1);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var left = workers.submit(() -> {
                start.await();
                return register(first, a);
            });
            var right = workers.submit(() -> {
                start.await();
                return register(second, b);
            });
            start.countDown();
            var responses = List.of(left.get(), right.get());
            for (var response : responses) {
                if (response.statusCode() == 201) {
                    trackCreatedAccount(json.readTree(response.body()).required("id").longValue());
                }
            }
            assertThat(responses).extracting(response -> response.statusCode()).containsExactlyInAnyOrder(201, 409);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM mdd_account WHERE username = ? OR email = ?",
                Integer.class, shared, shared)).isOne();
    }

    private String form(String username, String email, String password) throws Exception {
        return json.writeValueAsString(Map.of("username", username, "email", email, "password", password));
    }

    private HttpResponse<String> register(Session session, String body) throws Exception {
        return call("POST", "/api/users", session.cookie(), session.token(), body);
    }
}
