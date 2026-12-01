package com.openclassrooms.mddapi.identity.internal;

import java.io.IOException;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.openclassrooms.mddapi.identity.AccountPrincipal;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.NonNull;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Expose le profil privé du membre courant et traduit les refus de mise à jour en réponses HTTP. */
@RestController
@RequestMapping("/api/me")
class ProfileController {
    private final ProfileService profiles;

    private final IdentityRequestBody reader;
    private final SecurityContextLogoutHandler logout;

    /**
     * Relie le contrat HTTP du profil à sa gestion métier et à la déconnexion.
     * @param profiles service de lecture et de modification du profil
     * @param json convertisseur utilisé pour les champs de la demande
     * @param logout gestionnaire de fermeture de la session courante
     */
    ProfileController(ProfileService profiles, ObjectMapper json, SecurityContextLogoutHandler logout) {
        this.reader = new IdentityRequestBody(json);
        this.logout = logout;
        this.profiles = profiles;
    }

    /**
     * Lit le profil du titulaire identifié par la session.
     * @param principal identité issue de la session authentifiée
     * @return profil privé, ou statut 401 si le compte a disparu
     */
    @GetMapping
    ResponseEntity<?> current(@AuthenticationPrincipal AccountPrincipal principal) {
        var profile = profiles.find(principal.accountId());
        if (profile.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore())
                    .body(ProblemDetail.forStatus(HttpStatus.UNAUTHORIZED));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(profile.get());
    }

    /**
     * Applique les champs du PATCH et clôt la session courante après un changement de mot de passe.
     * @param principal titulaire du profil et version des identifiants
     * @param authentication contexte à fermer si le mot de passe change
     * @param request requête contenant les champs modifiés
     * @param response réponse associée à la session
     * @return profil mis à jour, avec interdiction de mise en cache
     * @throws IOException si le corps de la demande ne peut pas être lu
     */
    @PatchMapping
    ResponseEntity<AccountProfile> update(@AuthenticationPrincipal AccountPrincipal principal, Authentication authentication,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        var body = reader.readFields(request, Set.of("username", "email", "newPassword", "currentPassword"), 1);
        var updated = profiles.update(principal, body.path("username").textValue(), body.path("email").textValue(),
                body.path("currentPassword").textValue(), body.path("newPassword").textValue());
        if (body.has("newPassword")) logout.logout(request, response, authentication);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(updated);
    }

    /**
     * Conserve le statut d’un refus de lecture du corps JSON.
     * @param error erreur déclarée par le lecteur HTTP
     * @return problème générique dont le stockage en cache est interdit
     */
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ProblemDetail> invalidUpdate(ResponseStatusException error) {
        return problem(error.getStatusCode());
    }

    /**
     * Traduit chaque refus métier de modification du profil dans le contrat HTTP.
     * @param error motif signalé par le service
     * @return problème générique dont le statut correspond au motif
     */
    @ExceptionHandler(ProfileUpdateRejected.class)
    ResponseEntity<ProblemDetail> rejectedUpdate(ProfileUpdateRejected error) {
        var status = switch (error.reason) {
            case INVALID_INPUT -> HttpStatus.BAD_REQUEST;
            case STALE_SESSION -> HttpStatus.UNAUTHORIZED;
            case INCORRECT_PASSWORD -> HttpStatus.UNPROCESSABLE_ENTITY;
            case IDENTIFIER_TAKEN -> HttpStatus.CONFLICT;
        };
        return problem(status);
    }

    /**
     * Construit l’erreur du profil sans exposer les données du titulaire et interdit sa mise en cache.
     * @param status statut HTTP obtenu lors de la lecture ou de la modification
     * @return réponse contenant le problème générique associé au statut
     */
    private static ResponseEntity<ProblemDetail> problem(@NonNull HttpStatusCode status) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(ProblemDetail.forStatus(status));
    }
}
