package com.openclassrooms.mddapi.api;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import static org.assertj.core.api.Assertions.assertThat;

/** Vérifie les informations et les privilèges des sondes Actuator avec la configuration par défaut. */
class HealthProbeTests extends SessionHttpFixture {

    /**
     * Vérifie que les lectures de disponibilité et de vitalité révèlent uniquement le statut sans créer de session.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void anonymousProbesReturnOnlyStatusWithoutIssuingASession() throws Exception {
        for (String group : List.of("liveness", "readiness")) {
            var response = get("/actuator/health/" + group, null);
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(json.readTree(response.body())).isEqualTo(json.createObjectNode().put("status", "UP"));
            assertThat(response.headers().allValues(HttpHeaders.SET_COOKIE)).isEmpty();
        }
    }

    /**
     * Contrôle le refus d’une écriture sur la sonde de disponibilité avant émission d’un cookie.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void aWriteToAProbeIsDeniedWithoutAllocatingASession() throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/actuator/health/readiness"))
            .POST(HttpRequest.BodyPublishers.noBody()).build();
        var response = client.send(request, HttpResponse.BodyHandlers.discarding());
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().allValues(HttpHeaders.SET_COOKIE)).isEmpty();
    }

    /**
     * Vérifie que les autres ressources de gestion restent inaccessibles à un membre authentifié.
     *
     * @throws Exception si les échanges HTTP du scénario ne peuvent pas être exécutés
     */
    @Test
    void aMemberCannotReadOtherManagementResources() throws Exception {
        var session = authenticate(account());
        for (String path : List.of("/actuator", "/actuator/health", "/actuator/health/db", "/actuator/env", "/actuator/prometheus")) {
            assertThat(get(path, session.cookie()).statusCode()).as(path).isEqualTo(403);
        }
    }

    private HttpResponse<String> get(String path, String cookie) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (cookie != null) {
            request.header(HttpHeaders.COOKIE, cookie);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
