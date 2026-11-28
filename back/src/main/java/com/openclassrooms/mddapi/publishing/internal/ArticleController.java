package com.openclassrooms.mddapi.publishing.internal;

import java.io.IOException;
import java.net.URI;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openclassrooms.mddapi.http.JsonRequestBody;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@RestController
class ArticleController {
    record Created(long id) {}

    private final ArticleService articles;
    private final JsonRequestBody reader;

    ArticleController(ArticleService articles, ObjectMapper json) {
        this.articles = articles;
        this.reader = new JsonRequestBody(json, 128 * 1024);
    }

    @PostMapping("/api/articles")
    ResponseEntity<Created> publish(@AuthenticationPrincipal AccountPrincipal account, HttpServletRequest request)
            throws IOException {
        var draft = ArticleDraft.from(reader.readObject(request))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        long id = articles.publish(account.accountId(), draft)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.created(URI.create("/api/articles/" + id)).cacheControl(CacheControl.noStore())
                .body(new Created(id));
    }

    @GetMapping("/api/articles/{id}")
    ResponseEntity<ArticleDetail> detail(@PathVariable long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(articles.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ProblemDetail> problem(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(ProblemDetail.forStatus(error.getStatusCode()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> invalidId() {
        return problem(new ResponseStatusException(HttpStatus.BAD_REQUEST));
    }
}
