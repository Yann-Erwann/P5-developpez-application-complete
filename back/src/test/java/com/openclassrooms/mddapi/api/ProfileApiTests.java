package com.openclassrooms.mddapi.api;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import static org.assertj.core.api.Assertions.assertThat;

/** Exerce la lecture et la modification du profil avec plusieurs comptes et sessions simultanées. */
class ProfileApiTests extends SessionHttpFixture {
    /**
     * Contrôle le titulaire du profil même si la requête désigne un autre compte, puis vérifie la révocation de la session.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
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

    /**
     * Supprime le titulaire en base et vérifie que son cookie ne donne plus accès au profil.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void refusesAnExistingSessionIfItsAccountNoLongerExists() throws Exception {
        var gone = account();
        var session = authenticate(gone);
        jdbc.update("DELETE FROM mdd_account WHERE id = ?", gone.id());
        assertProblem(call("GET", "/api/me", session.cookie(), null, null), 401);
    }

    /**
     * Met à jour séparément le nom et l’e-mail et vérifie le résultat depuis les deux sessions du membre.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void changesOnlySuppliedFieldsAndKeepsSessionsOnIdentifierEdits() throws Exception {
        var owner = account();
        var first = authenticate(owner);
        var second = authenticate(owner);
        String newName = owner.username() + "-new";
        var response = patch(first, Map.of("username", " " + newName + " "));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        assertThat(json.readTree(response.body())).isEqualTo(json.readTree(json.writeValueAsString(Map.of(
                "id", owner.id(), "username", newName, "email", owner.email()))));
        var updated = new Account(owner.id(), newName, "updated-" + owner.email(), owner.password());
        assertThat(patch(second, Map.of("email", updated.email())).statusCode()).isEqualTo(200);
        assertProfile("/api/me", first, updated);
        assertProfile("/api/me", authenticate(updated), updated);
    }

    /**
     * Contrôle que les modifications refusées préservent intégralement le profil initial et celui de l’autre membre.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void rejectsConflictsBadCredentialsAndInvalidRequestsWithoutPartialWrites() throws Exception {
        var owner = account();
        var other = account();
        var first = authenticate(owner);
        var anonymous = csrf(null);
        assertProblem(patch(anonymous, Map.of("username", "test")), 401);
        assertProblem(call("PATCH", "/api/me", first.cookie(), null, "{}"), 403);
        assertProblem(call("PATCH", "/api/me", first.cookie(), anonymous.token(), "{}"), 403);
        assertProblem(patch(first, Map.of("username", other.email().toUpperCase(Locale.ROOT), "email", "free@example.test")), 409);
        assertProblem(patch(first, Map.of("username", "changed", "currentPassword", "incorrect", "newPassword", owner.password())), 422);
        for (var invalid : List.of(Map.<String, String>of(), Map.of("id", "7"), Map.of("email", "bad"),
                Map.of("username", " "), Map.of("newPassword", owner.password()), Map.of("currentPassword", owner.password()),
                Map.of("currentPassword", owner.password(), "newPassword", "short"))) {
            assertProblem(patch(first, invalid), 400);
        }
        assertProfile("/api/me", first, owner);
        assertProfile("/api/me", authenticate(other), other);
    }

    /**
     * Change le mot de passe puis vérifie la révocation de toutes les sessions du titulaire et la continuité des autres comptes.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void changingPasswordRevokesBothOwnerSessionsAndPreservesAnotherAccount() throws Exception {
        var owner = account();
        var first = authenticate(owner);
        var second = authenticate(owner);
        var other = account();
        var unaffected = authenticate(other);
        var updated = new Account(owner.id(), owner.username() + "-new", "new-" + owner.email(), owner.password() + "2");
        var result = patch(first, Map.of("currentPassword", owner.password(), "newPassword", updated.password(),
                "username", updated.username(), "email", updated.email()));
        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(json.readTree(result.body()).size()).isEqualTo(3);
        assertProblem(call("GET", "/api/topics", second.cookie(), null, null), 401);
        assertProblem(call("GET", "/api/me", first.cookie(), null, null), 401);
        assertProfile("/api/me", unaffected, other);
        var guest = csrf(null);
        assertProblem(login(guest.cookie(), guest.token(), updated.email(), owner.password()), 401);
        assertProfile("/api/me", authenticate(updated), updated);
    }

    /**
     * Met en concurrence deux modifications de profil sur un même identifiant de connexion et vérifie son unicité en base.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void concurrentProfileEditsCanClaimASharedLoginIdentifierOnlyOnce() throws Exception {
        var first = authenticate(account());
        var second = authenticate(account());
        String shared = UUID.randomUUID() + "@example.org";
        var start = new CountDownLatch(1);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var username = workers.submit(() -> {
                start.await();
                return patch(first, Map.of("username", shared.toUpperCase(Locale.ROOT))).statusCode();
            });
            var email = workers.submit(() -> {
                start.await();
                return patch(second, Map.of("email", shared)).statusCode();
            });
            start.countDown();
            assertThat(List.of(username.get(), email.get())).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM mdd_account WHERE username = ? OR email = ?",
                Integer.class, shared, shared)).isOne();
    }

    private HttpResponse<String> patch(Session session, Map<String, String> fields) throws Exception {
        return call("PATCH", "/api/me", session.cookie(), session.token(), json.writeValueAsString(fields));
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
