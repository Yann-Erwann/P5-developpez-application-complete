package com.openclassrooms.mddapi.api;

import java.net.http.HttpClient;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import static org.assertj.core.api.Assertions.assertThat;

/** Suit le cookie, le jeton CSRF et les lignes Spring Session pendant un parcours de connexion. */
class SessionApiTests extends SessionHttpFixture {
    /**
     * Suit la rotation des identifiants à la connexion, la réouverture du client et la révocation en base à la déconnexion.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void loginRotatesCookieAndCsrfAndLogoutRevokesThePersistedSession() throws Exception {
        var account = account();
        var anonymous = csrf(null);
        assertProblem(login(anonymous.cookie(), null, account.email(), account.password()), 403);
        String queryToken = URLEncoder.encode(anonymous.token(), StandardCharsets.UTF_8);
        assertProblem(call("POST", "/api/session?_csrf=" + queryToken, anonymous.cookie(), null, "{}"), 403);
        String id = new String(Base64.getDecoder().decode(anonymous.cookie().substring("SESSION=".length())), StandardCharsets.US_ASCII);
        assertThat(jdbc.queryForObject("SELECT MAX_INACTIVE_INTERVAL FROM SPRING_SESSION WHERE SESSION_ID = ?", Integer.class, id))
                .isEqualTo(300);
        var noSession = call("POST", "/api/session", null, null, "{}");
        assertProblem(noSession, 403);
        assertThat(noSession.headers().allValues(HttpHeaders.SET_COOKIE)).isEmpty();
        var other = csrf(null);
        assertProblem(login(anonymous.cookie(), other.token(), account.email(), account.password()), 403);
        assertProblem(login(anonymous.cookie(), anonymous.token(), account.email(), "wrong"), 401);

        var success = login(anonymous.cookie(), anonymous.token(), account.email(), account.password());
        assertThat(success.statusCode()).isEqualTo(204);
        assertThat(success.body()).isEmpty();
        String freshCookie = cookie(success);
        String setCookie = success.headers().firstValue(HttpHeaders.SET_COOKIE).orElseThrow();
        assertThat(setCookie).contains("HttpOnly", "Secure", "SameSite=Lax", "Max-Age=604800", "Path=/");
        assertThat(freshCookie).isNotEqualTo(anonymous.cookie());
        assertProblem(call("GET", "/api/topics", anonymous.cookie(), null, null), 401);
        assertProblem(call("DELETE", "/api/session", freshCookie, anonymous.token(), null), 403);

        // Reopen a client with the persisted cookie. The loopback server uses HTTP during this test.
        client = HttpClient.newHttpClient();
        var reopened = csrf(freshCookie);
        assertThat(reopened.token()).isNotEqualTo(anonymous.token());
        var logout = call("DELETE", "/api/session", freshCookie, reopened.token(), null);
        assertThat(logout.statusCode()).isEqualTo(204);
        assertThat(logout.headers().firstValue(HttpHeaders.SET_COOKIE).orElseThrow()).contains("Max-Age=0");
        assertProblem(call("GET", "/api/topics", freshCookie, null, null), 401);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?", Integer.class,
                Long.toString(account.id()))).isZero();
    }

    /**
     * Simule en base une journée d’inactivité et vérifie le rejet du cookie correspondant.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void expiredIdleSessionLosesAccess() throws Exception {
        var account = account();
        var session = authenticate(account);
        String name = Long.toString(account.id());
        assertThat(jdbc.queryForObject("SELECT MAX_INACTIVE_INTERVAL FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?",
                Integer.class, name)).isEqualTo(86400);
        long now = Instant.now().toEpochMilli();
        long idle = Duration.ofDays(1).toMillis();
        assertThat(jdbc.update("UPDATE SPRING_SESSION SET LAST_ACCESS_TIME = ?, EXPIRY_TIME = ? WHERE PRINCIPAL_NAME = ?",
                now - idle - 1, now - 1, name)).isOne();
        assertProblem(call("GET", "/api/topics", session.cookie(), null, null), 401);
    }

    /**
     * Vérifie les refus de connexion pour des champs inattendus puis le délai annoncé après épuisement du quota.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void rejectsUnknownFieldsAndLimitsRepeatedInvalidCredentials() throws Exception {
        var session = csrf(null);
        assertProblem(call("POST", "/api/session", session.cookie(), session.token(),
                "{\"identifier\":\"a\",\"password\":\"b\",\"accountId\":1}"), 400);
        var owner = account();
        for (int i = 0; i < 10; i++) {
            assertProblem(login(session.cookie(), session.token(), owner.username(), "wrong"), 401);
        }
        var limited = login(session.cookie(), session.token(), owner.username(), "wrong");
        assertProblem(limited, 429);
        assertThat(Long.parseLong(limited.headers().firstValue(HttpHeaders.RETRY_AFTER).orElseThrow())).isBetween(1L, 300L);
        var ownerBrowser = csrf(null);
        assertThat(login(ownerBrowser.cookie(), ownerBrowser.token(), owner.username(), owner.password()).statusCode())
                .isEqualTo(204);
    }
}
