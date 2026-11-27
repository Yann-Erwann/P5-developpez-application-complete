package com.openclassrooms.mddapi.identity.internal;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.filter.OncePerRequestFilter;

final class SessionLifetime extends OncePerRequestFilter {
    static final Duration MAXIMUM = Duration.ofDays(7);
    private static final String DEADLINE = SessionLifetime.class.getName() + ".deadline";

    private final Clock clock;

    SessionLifetime(Clock clock) {
        this.clock = clock;
    }

    void start(HttpSession session) {
        session.setAttribute(DEADLINE, clock.instant().plus(MAXIMUM).toEpochMilli());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var session = request.getSession(false);
        if (session != null && session.getAttribute(DEADLINE) instanceof Long deadline && clock.millis() >= deadline) {
            session.invalidate();
        }
        chain.doFilter(request, response);
    }
}
