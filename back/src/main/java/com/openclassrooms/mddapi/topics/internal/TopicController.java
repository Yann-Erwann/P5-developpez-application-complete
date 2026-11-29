package com.openclassrooms.mddapi.topics.internal;

import java.io.IOException;
import java.util.List;

import com.openclassrooms.mddapi.identity.AccountPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Traite les requêtes de consultation du catalogue et de gestion des abonnements du membre. */
@RestController
@RequestMapping("/api")
class TopicController {

    private final TopicCatalog catalog;

    /**
     * Raccorde les routes du catalogue à la gestion des abonnements.
     * @param catalog service de lecture et de mise à jour du catalogue personnalisé
     */
    TopicController(TopicCatalog catalog) {
        this.catalog = catalog;
    }

    /**
     * Renvoie les thèmes du catalogue avec l’état d’abonnement du membre connecté.
     * @param account membre authentifié
     * @param subscribed filtre facultatif, vrai pour les thèmes suivis et faux pour les autres
     * @return liste filtrée ou catalogue complet si le filtre est absent
     */
    @GetMapping(path = "/topics", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<List<TopicSummary>> list(@AuthenticationPrincipal AccountPrincipal account,
            @RequestParam(required = false) Boolean subscribed) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(catalog.listForAccount(account.accountId(), subscribed));
    }

    /**
     * Applique au compte connecté l’état d’abonnement demandé par la méthode HTTP.
     * @param account membre authentifié
     * @param topicId identifiant du thème visé
     * @param request requête PUT ou DELETE dont le corps doit être vide
     * @return réponse 204, erreur 400 si le corps contient des données, ou 404 si le thème est absent
     * @throws IOException si le corps de la requête ne peut pas être lu
     */
    @RequestMapping(path = "/me/subscriptions/{topicId}", method = {RequestMethod.PUT, RequestMethod.DELETE})
    ResponseEntity<?> changeSubscription(@AuthenticationPrincipal AccountPrincipal account, @PathVariable long topicId,
            HttpServletRequest request) throws IOException {
        if (request.getInputStream().read() != -1) {
            return badRequest();
        }
        if (!catalog.setSubscription(account.accountId(), topicId, "PUT".equals(request.getMethod()))) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).cacheControl(CacheControl.noStore())
                    .body(ProblemDetail.forStatus(HttpStatus.NOT_FOUND));
        }
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    /**
     * Signale un paramètre de route ou de filtre invalide, ou un corps inattendu.
     * @return problème HTTP 400
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> badRequest() {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(ProblemDetail.forStatus(HttpStatus.BAD_REQUEST));
    }
}
