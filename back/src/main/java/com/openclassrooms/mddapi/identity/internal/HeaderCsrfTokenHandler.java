package com.openclassrooms.mddapi.identity.internal;

import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;

/** Expose le jeton CSRF masqué et exige un en-tête pour résoudre la valeur envoyée par le client. */
final class HeaderCsrfTokenHandler implements CsrfTokenRequestHandler {
    private final XorCsrfTokenRequestAttributeHandler masked = new XorCsrfTokenRequestAttributeHandler();

    /** Utilise le masquage XOR de Spring Security pour les jetons envoyés au navigateur. */
    HeaderCsrfTokenHandler() {}

    /**
     * Expose le jeton masqué comme attribut de la requête.
     * @param request requête destinée au contrôleur
     * @param response réponse courante
     * @param token fournisseur du jeton de session
     */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> token) {
        masked.handle(request, response, token);
    }

    /**
     * Résout le jeton masqué lorsque son en-tête est présent.
     * @param request requête contenant le jeton soumis
     * @param token jeton attendu et nom de son en-tête
     * @return valeur démasquée à vérifier ou {@code null} si elle est absente ou invalide
     */
    @Override
    public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken token) {
        return request.getHeader(token.getHeaderName()) == null ? null : masked.resolveCsrfTokenValue(request, token);
    }
}
