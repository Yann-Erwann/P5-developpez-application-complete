package com.openclassrooms.mddapi.identity.internal;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import com.openclassrooms.mddapi.identity.AccountPrincipal;
import org.springframework.lang.NonNull;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.filter.OncePerRequestFilter;

final class SessionLifetime extends OncePerRequestFilter {
    static final Duration MAXIMUM = Duration.ofDays(7);
    private static final String DEADLINE = SessionLifetime.class.getName() + ".deadline";

    private final Clock clock;

    private final AccountRepository accounts;
    private final SecurityContextLogoutHandler logout;

    SessionLifetime(Clock clock, AccountRepository accounts, SecurityContextLogoutHandler logout) {
        this.accounts = accounts;
        this.logout = logout;
        this.clock = clock;
    }

    void start(HttpSession session) {
        session.setAttribute(DEADLINE, clock.instant().plus(MAXIMUM).toEpochMilli());
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
            @NonNull FilterChain chain) throws IOException, ServletException {
        var session = request.getSession(false);
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean expired = session != null && session.getAttribute(DEADLINE) instanceof Long deadline && clock.millis() >= deadline;
        if (expired || (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal
                && !accounts.hasCredentialVersion(principal.accountId(), principal.credentialVersion()))) {
            logout.logout(request, response, authentication);
        }
        chain.doFilter(request, response);
    }
}
