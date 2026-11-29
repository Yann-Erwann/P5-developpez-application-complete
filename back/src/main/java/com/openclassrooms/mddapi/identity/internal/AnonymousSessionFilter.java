package com.openclassrooms.mddapi.identity.internal;

import java.io.IOException;
import java.time.Duration;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/** Borne la création de sessions anonymes lors de la récupération du premier jeton CSRF. */
final class AnonymousSessionFilter extends OncePerRequestFilter {
    private static final RequestMatcher BOOTSTRAP = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/api/csrf");
    private static final int IDLE_SECONDS = (int) Duration.ofMinutes(5).toSeconds();
    private final RequestBudget creations;
    private final ApiProblems problems;

    /**
     * Associe la première demande de jeton aux quotas par adresse et par instance.
     * @param creations budget des créations de sessions
     * @param problems rédacteur des refus HTTP
     */
    AnonymousSessionFilter(RequestBudget creations, ApiProblems problems) {
        this.creations = creations;
        this.problems = problems;
    }

    /**
     * Accorde une session de courte durée au premier GET CSRF et refuse les écritures sans session.
     * @param request requête courante
     * @param response réponse recevant le refus éventuel et le délai avant nouvel essai
     * @param chain chaîne poursuivie si la demande est admise
     * @throws IOException si une lecture ou écriture échoue
     * @throws ServletException si un filtre suivant échoue
     */
    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
            @NonNull FilterChain chain) throws IOException, ServletException {
        if (request.getSession(false) == null) {
            if (BOOTSTRAP.matches(request)) {
                long retry = creations.reserveOrRetryAfterSeconds(request.getRemoteAddr(), "all");
                if (retry > 0) {
                    response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retry));
                    problems.write(response, HttpStatus.TOO_MANY_REQUESTS);
                    return;
                }
                request.getSession().setMaxInactiveInterval(IDLE_SECONDS);
            } else if (CsrfFilter.DEFAULT_CSRF_MATCHER.matches(request)) {
                // An unsafe request without a session cannot carry a valid session token.
                problems.write(response, HttpStatus.FORBIDDEN);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
