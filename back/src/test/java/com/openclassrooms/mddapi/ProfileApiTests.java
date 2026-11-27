package com.openclassrooms.mddapi;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import static org.assertj.core.api.Assertions.assertThat;

class ProfileApiTests extends SessionHttpFixture {
    @Test
    void returnsOnlyTheCurrentAccountsProfileAndRejectsAnAnonymousOrRevokedSession() throws Exception {
        assertProblem(call("GET", "/api/me", null, null, null), 401);
        var alice = account();
        var bob = account();
        var first = authenticate(alice);
        var second = authenticate(bob);
        assertProfile("/api/me?accountId=" + bob.id(), first, alice);
        assertProfile("/api/me", second, bob);
        assertThat(call("DELETE", "/api/session", first.cookie(), first.token(), null).statusCode()).isEqualTo(204);
        assertProblem(call("GET", "/api/me", first.cookie(), null, null), 401);
        assertProfile("/api/me", second, bob);
    }

    @Test
    void refusesAnExistingSessionIfItsAccountNoLongerExists() throws Exception {
        var gone = account();
        var session = authenticate(gone);
        jdbc.update("DELETE FROM mdd_account WHERE id = ?", gone.id());
        assertProblem(call("GET", "/api/me", session.cookie(), null, null), 401);
    }

    private void assertProfile(String path, Session session, Account expected) throws Exception {
        var response = call("GET", path, session.cookie(), null, null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        var expectedBody = json.writeValueAsString(Map.of(
                "id", expected.id(), "username", expected.username(), "email", expected.email()));
        assertThat(json.readTree(response.body())).isEqualTo(json.readTree(expectedBody));
    }
}
