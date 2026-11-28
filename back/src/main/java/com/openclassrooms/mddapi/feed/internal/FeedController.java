package com.openclassrooms.mddapi.feed.internal;

import com.openclassrooms.mddapi.identity.AccountPrincipal;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
class FeedController {
    private final ArticleFeed feed;

    FeedController(ArticleFeed feed) {
        this.feed = feed;
    }

    @GetMapping(path = "/api/feed", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> list(@AuthenticationPrincipal AccountPrincipal account,
            @RequestParam(defaultValue = "desc") String order,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        if ((!order.equals("asc") && !order.equals("desc")) || page < 0 || page > ArticleFeed.LAST_PAGE || size < 1 || size > 50) {
            return invalidPage();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(feed.forAccount(account.accountId(), order.equals("asc"), page, size));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> invalidPage() {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PROBLEM_JSON_VALUE)
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                        "Utilisez order=asc ou desc, une page de 0 à 99 et une taille de 1 à 50."));
    }
}
