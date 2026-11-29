package com.openclassrooms.mddapi.identity.internal;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.lang.NonNull;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.mockito.Mockito.mock;
import static org.assertj.core.api.Assertions.assertThat;

/** Contrôle la durée absolue de la session avec une horloge fixe aux bornes de validité. */
class SessionLifetimeTests {
    /**
     * Compare deux accès situés de part et d’autre de la date limite absolue fixée à la connexion.
     *
     * @throws Exception si le filtre échoue pendant un accès à la session simulée
     */
    @Test
    void expiresAtTheOriginalLoginDeadlineEvenAfterRecentActivity() throws Exception {
        var loginTime = Instant.parse("2026-11-27T12:00:00Z");
        var deadline = loginTime.plus(SessionLifetime.MAXIMUM);
        var session = new MockHttpSession();
        lifetimeAt(loginTime).start(session);

        accessAt(session, deadline.minusMillis(1));
        assertThat(session.isInvalid()).isFalse();
        accessAt(session, deadline);
        assertThat(session.isInvalid()).isTrue();
    }

    private SessionLifetime lifetimeAt(Instant instant) {
        return new SessionLifetime(Clock.fixed(instant, ZoneOffset.UTC), mock(AccountRepository.class),
                new SecurityContextLogoutHandler());
    }

    private void accessAt(@NonNull MockHttpSession session, Instant now) throws Exception {
        var request = new MockHttpServletRequest();
        request.setSession(session);
        var lifetime = lifetimeAt(now);
        lifetime.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
    }
}
