package com.openclassrooms.mddapi.identity.internal;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;

class SessionLifetimeTests {
    @Test
    void expiresAtTheOriginalLoginDeadlineEvenAfterRecentActivity() throws Exception {
        var loginTime = Instant.parse("2026-11-27T12:00:00Z");
        var deadline = loginTime.plus(SessionLifetime.MAXIMUM);
        var session = new MockHttpSession();
        new SessionLifetime(Clock.fixed(loginTime, ZoneOffset.UTC)).start(session);

        accessAt(session, deadline.minusMillis(1));
        assertThat(session.isInvalid()).isFalse();
        accessAt(session, deadline);
        assertThat(session.isInvalid()).isTrue();
    }

    private void accessAt(MockHttpSession session, Instant now) throws Exception {
        var request = new MockHttpServletRequest();
        request.setSession(session);
        var lifetime = new SessionLifetime(Clock.fixed(now, ZoneOffset.UTC));
        lifetime.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
    }
}
