package com.openclassrooms.mddapi.identity.internal;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/** Vérifie les quotas de création de session et de tentatives avec un temps de référence contrôlé. */
class RequestBudgetTests {
    /**
     * Exerce le filtre sur plusieurs adresses et vérifie qu’aucune session n’est allouée au-delà du quota.
     *
     * @throws Exception si le filtre échoue lors du traitement de la requête simulée
     */
    @Test
    void boundsSessionAllocationBeforeItReachesTheServlet() throws Exception {
        var filter = new AnonymousSessionFilter(new RequestBudget(() -> 0, 1, 2), new ApiProblems(new ObjectMapper()));
        var peers = List.of("A", "A", "B", "C");
        for (int i = 0; i < peers.size(); i++) {
            var request = new MockHttpServletRequest("GET", "/api/csrf");
            request.setRemoteAddr(Objects.requireNonNull(peers.get(i)));
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            boolean limited = i == 1 || i == 3;
            assertThat(response.getStatus()).isEqualTo(limited ? 429 : 200);
            if (limited) {
                assertThat(request.getSession(false)).isNull();
            } else {
                assertThat(request.getSession(false)).isNotNull();
            }
        }
    }

    /** Avance l’horloge pour distinguer l’épuisement du quota de la session de celui de l’adresse partagée. */
    @Test
    void limitsThePeerAcrossSessionsAndWaitsUntilBothQuotasAreAvailable() {
        var clock = new AtomicLong();
        var attempts = new RequestBudget(clock::get, 10, 60);
        for (int session = 0; session < 5; session++) {
            for (int count = 0; count < 10; count++) {
                assertThat(attempts.reserveOrRetryAfterSeconds("browser-" + session, "proxy")).isZero();
            }
            assertThat(attempts.reserveOrRetryAfterSeconds("browser-" + session, "proxy")).isEqualTo(300);
        }
        clock.set(TimeUnit.MILLISECONDS.toNanos(40_500));
        for (int count = 0; count < 10; count++) {
            assertThat(attempts.reserveOrRetryAfterSeconds("late-browser", "proxy")).isZero();
        }
        assertThat(attempts.reserveOrRetryAfterSeconds("new-browser", "proxy")).isEqualTo(260);
        assertThat(attempts.reserveOrRetryAfterSeconds("late-browser", "proxy")).isEqualTo(300);
        assertThat(attempts.reserveOrRetryAfterSeconds("other-browser", "other-proxy")).isZero();
        clock.set(TimeUnit.SECONDS.toNanos(300));
        assertThat(attempts.reserveOrRetryAfterSeconds("late-browser", "proxy")).isEqualTo(41);
        assertThat(attempts.reserveOrRetryAfterSeconds("new-browser", "proxy")).isZero();
        clock.set(TimeUnit.MILLISECONDS.toNanos(340_500));
        assertThat(attempts.reserveOrRetryAfterSeconds("late-browser", "proxy")).isZero();
    }
}
