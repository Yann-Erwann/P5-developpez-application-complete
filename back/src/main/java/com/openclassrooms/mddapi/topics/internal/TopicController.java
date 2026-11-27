package com.openclassrooms.mddapi.topics.internal;

import java.util.List;

import com.openclassrooms.mddapi.identity.AccountPrincipal;
import org.springframework.http.CacheControl;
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
class TopicController {

    private final TopicCatalog catalog;

    TopicController(TopicCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping(path = "/api/topics", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<List<TopicSummary>> list(@AuthenticationPrincipal AccountPrincipal account,
            @RequestParam(required = false) Boolean subscribed) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(catalog.listForAccount(account.accountId(), subscribed));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> invalidFilter() {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(ProblemDetail.forStatus(HttpStatus.BAD_REQUEST));
    }
}
