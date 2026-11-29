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

/** Applique une durée absolue et révoque les sessions dont la version des identifiants a changé. */
final class SessionLifetime extends OncePerRequestFilter {
    /** Durée maximale d’une session authentifiée, comptée à partir de la connexion. */
    static final Duration MAXIMUM = Duration.ofDays(7);
    private static final String DEADLINE = SessionLifetime.class.getName() + ".deadline";

    private final Clock clock;

    private final AccountRepository accounts;
    private final SecurityContextLogoutHandler logout;

    /**
     * Configure les contrôles de durée et de révocation.
     * @param clock horloge de référence pour l’échéance absolue
     * @param accounts dépôt consulté pour la version actuelle des identifiants
     * @param logout gestionnaire chargé d’invalider une session expirée ou révoquée
     */
    SessionLifetime(Clock clock, AccountRepository accounts, SecurityContextLogoutHandler logout) {
        this.accounts = accounts;
        this.logout = logout;
        this.clock = clock;
    }

    /**
     * Enregistre l’échéance absolue dans la session authentifiée.
     * @param session session ouverte lors d’une connexion réussie
     */
    void start(HttpSession session) {
        session.setAttribute(DEADLINE, clock.instant().plus(MAXIMUM).toEpochMilli());
    }

    /**
     * Vérifie l’échéance et la version du compte avant de poursuivre la chaîne de sécurité.
     * @param request requête dont la session sera vérifiée
     * @param response réponse utilisée en cas de déconnexion
     * @param chain filtres appliqués après la vérification
     * @throws IOException si le traitement de la requête échoue lors d’une entrée-sortie
     * @throws ServletException si un filtre suivant échoue
     */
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
