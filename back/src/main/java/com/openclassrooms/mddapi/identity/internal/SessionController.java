package com.openclassrooms.mddapi.identity.internal;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Fournit le jeton CSRF attendu par le client et ferme les sessions authentifiées. */
@RestController
@RequestMapping("/api")
class SessionController {
    private final SecurityContextLogoutHandler logout;

    /**
     * Réutilise le gestionnaire de déconnexion de la configuration de sécurité.
     * @param logout gestionnaire chargé d’invalider la session et son contexte
     */
    SessionController(SecurityContextLogoutHandler logout) {
        this.logout = logout;
    }

    /**
     * Expose la valeur masquée que le client doit présenter pour une écriture.
     * @param token jeton CSRF de la session fourni par Spring Security
     * @return enveloppe JSON avec le jeton à placer dans l’en-tête
     */
    @GetMapping("/csrf")
    TokenResponse csrf(CsrfToken token) {
        return new TokenResponse(token.getToken());
    }

    /**
     * Invalide la session courante et efface son contexte d’authentification.
     * @param request requête de déconnexion
     * @param response réponse associée à la session
     * @param authentication authentification courante
     */
    @DeleteMapping("/session")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void close(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        logout.logout(request, response, authentication);
    }

    /**
     * Corps JSON renvoyé à la demande de jeton.
     * @param token valeur à transmettre à la prochaine écriture
     */
    record TokenResponse(String token) {}
}
