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

@RestController
@RequestMapping("/api/articles")
class ArticleController {
    record Created(long id) {}

    private final ArticleService articles;
    private final JsonRequestBody reader;

    ArticleController(ArticleService articles, ObjectMapper json) {
        this.articles = articles;
        this.reader = new JsonRequestBody(json, 128 * 1024);
    }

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

    @GetMapping("/{id}")
    ResponseEntity<ArticleDetail> detail(@PathVariable long id, @RequestParam(required = false) Long afterComment) {
        if (afterComment != null && afterComment <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(articles.find(id, afterComment)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    @ExceptionHandler(ArticleService.CommentRateLimitExceeded.class)
    ResponseEntity<ProblemDetail> commentRateLimit() {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.RETRY_AFTER, "60").header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PROBLEM_JSON_VALUE)
                .body(ProblemDetail.forStatus(HttpStatus.TOO_MANY_REQUESTS));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ProblemDetail> problem(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PROBLEM_JSON_VALUE)
                .body(ProblemDetail.forStatus(error.getStatusCode()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> invalidId() {
        return problem(new ResponseStatusException(HttpStatus.BAD_REQUEST));
    }
}
