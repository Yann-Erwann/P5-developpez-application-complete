package com.openclassrooms.mddapi.publishing.internal;

import java.io.IOException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openclassrooms.mddapi.http.JsonRequestBody;
import com.openclassrooms.mddapi.identity.AccountPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

/** Expose le détail, la publication et la discussion d’un article aux membres authentifiés. */
@RestController
@RequestMapping("/api/articles")
class ArticleController {
    /**
     * Réponse à la création d’un article.
     * @param id identifiant également transmis dans l’en-tête Location
     */
    record Created(long id) {}

    private final ArticleService articles;
    private final JsonRequestBody reader;

    /**
     * Raccorde les opérations HTTP au service et configure la lecture bornée du JSON.
     * @param articles service transactionnel des publications
     * @param json configuration JSON commune à l’application
     */
    ArticleController(ArticleService articles, ObjectMapper json) {
        this.articles = articles;
        this.reader = new JsonRequestBody(json, 128 * 1024);
    }

    /**
     * Valide le contenu à publier et fournit l’adresse du nouvel article.
     * @param account membre authentifié qui signe l’article
     * @param request requête JSON contenant le thème, le titre et le corps
     * @return réponse 201 avec l’identifiant créé et l’en-tête Location
     * @throws IOException si la lecture de la requête échoue
     * @throws ResponseStatusException si la requête est invalide ou si le thème est absent
     */
    @PostMapping
    ResponseEntity<Created> publish(@AuthenticationPrincipal AccountPrincipal account, HttpServletRequest request)
            throws IOException {
        var draft = ArticleDraft.from(reader.readObject(request))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        long id = articles.publish(account.accountId(), draft)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.LOCATION, "/api/articles/" + id)
                .cacheControl(CacheControl.noStore())
                .body(new Created(id));
    }

    /**
     * Publie le commentaire du membre sur l’article visé.
     * @param account membre authentifié qui signe le commentaire
     * @param id identifiant de l’article
     * @param request requête JSON contenant le texte du commentaire
     * @return réponse 201 contenant le commentaire publié
     * @throws IOException si la lecture de la requête échoue
     * @throws ResponseStatusException si la requête est invalide ou si l’article est absent
     * @throws ArticleService.CommentRateLimitExceeded si le membre a atteint son quota
     */
    @PostMapping("/{id}/comments")
    ResponseEntity<ArticleDetail.Comment> comment(@AuthenticationPrincipal AccountPrincipal account,
            @PathVariable long id, HttpServletRequest request) throws IOException {
        var object = reader.readObject(request);
        String body = PublicationText.read(object.path("body"), PublicationText.MAX_BODY_LENGTH);
        if (object.size() != 1 || body == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var comment = articles.comment(id, account.accountId(), body)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(comment);
    }

    /**
     * Renvoie l’article complet et la page de discussion qui suit le curseur.
     * @param id identifiant de l’article
     * @param afterComment identifiant positif du commentaire précédent, ou nul pour la première page
     * @return réponse 200 contenant l’article et ses commentaires
     * @throws ResponseStatusException si le curseur est invalide ou si l’article est absent
     */
    @GetMapping("/{id}")
    ResponseEntity<ArticleDetail> detail(@PathVariable long id, @RequestParam(required = false) Long afterComment) {
        if (afterComment != null && afterComment <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(articles.find(id, afterComment)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    /**
     * Traduit le dépassement du quota de commentaires en délai de nouvel essai.
     * @return problème HTTP 429 avec un délai de 60 secondes dans Retry-After
     */
    @ExceptionHandler(ArticleService.CommentRateLimitExceeded.class)
    ResponseEntity<ProblemDetail> commentRateLimit() {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.RETRY_AFTER, "60").header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PROBLEM_JSON_VALUE)
                .body(ProblemDetail.forStatus(HttpStatus.TOO_MANY_REQUESTS));
    }

    /**
     * Construit un problème JSON reprenant le statut HTTP de l’erreur.
     * @param error refus de la requête ou ressource introuvable
     * @return problème HTTP dont la mise en cache est interdite
     */
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ProblemDetail> problem(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PROBLEM_JSON_VALUE)
                .body(ProblemDetail.forStatus(error.getStatusCode()));
    }

    /**
     * Signale un identifiant ou un curseur impossible à convertir en entier.
     * @return problème HTTP 400
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> invalidId() {
        return problem(new ResponseStatusException(HttpStatus.BAD_REQUEST));
    }
}
