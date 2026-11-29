package com.openclassrooms.mddapi.identity.internal;

import java.io.IOException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AbstractAuthenticationProcessingFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.server.ResponseStatusException;

/** Lit les identifiants de connexion JSON et limite les tentatives par session et adresse du pair réseau. */
final class JsonLoginFilter extends AbstractAuthenticationProcessingFilter {
    private final IdentityRequestBody reader;
    private final ApiProblems problems;
    private final RequestBudget attempts;

    /**
     * Configure le traitement de {@code POST /api/session}.
     * @param manager gestionnaire chargé de vérifier les identifiants
     * @param json convertisseur des corps JSON
     * @param problems rédacteur des erreurs HTTP
     * @param attempts budget réservé aux connexions
     */
    JsonLoginFilter(AuthenticationManager manager, ObjectMapper json, ApiProblems problems, RequestBudget attempts) {
        super(PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/session"), manager);
        this.reader = new IdentityRequestBody(json);
        this.problems = problems;
        this.attempts = attempts;
    }

    /**
     * Vérifie la forme de la demande et réserve une tentative avant de déléguer l’authentification.
     * @param request demande de connexion présentant la session initialisée et ses identifiants
     * @param response réponse recevant un éventuel refus ou délai avant nouvel essai
     * @return authentification du membre, ou {@code null} si le filtre a déjà répondu
     * @throws IOException si la requête ou la réponse ne peut pas être traitée
     */
    @Override
    public Authentication attemptAuthentication(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        JsonNode credentials;
        try {
            credentials = reader.read(request, "identifier", "password");
        } catch (ResponseStatusException invalid) {
            problems.write(response, HttpStatus.valueOf(invalid.getStatusCode().value()));
            return null;
        }
        if (!validField(credentials.get("identifier"), 254) || !validField(credentials.get("password"), 1024)) {
            problems.write(response, HttpStatus.BAD_REQUEST);
            return null;
        }
        String identifier = credentials.get("identifier").textValue().strip();
        var session = request.getSession(false);
        if (session == null) {
            problems.write(response, HttpStatus.FORBIDDEN);
            return null;
        }
        long retry = attempts.reserveOrRetryAfterSeconds(session.getId(), request.getRemoteAddr());
        if (retry > 0) {
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retry));
            problems.write(response, HttpStatus.TOO_MANY_REQUESTS);
            return null;
        }
        var token = UsernamePasswordAuthenticationToken.unauthenticated(identifier, credentials.get("password").textValue());
        return getAuthenticationManager().authenticate(token);
    }

    /**
     * Vérifie un champ de connexion dont le lecteur JSON a déjà contrôlé le type texte.
     * @param field nœud textuel de l’identifiant ou du mot de passe
     * @param maximumLength longueur maximale en unités UTF-16
     * @return vrai si le texte contient un caractère autre qu’un espace et respecte la limite
     */
    private static boolean validField(JsonNode field, int maximumLength) {
        return !field.textValue().isBlank() && field.textValue().length() <= maximumLength;
    }
}
