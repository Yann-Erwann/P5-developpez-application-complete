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

@RestController
@RequestMapping("/api")
class TopicController {

    private final TopicCatalog catalog;

    TopicController(TopicCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping(path = "/topics", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<List<TopicSummary>> list(@AuthenticationPrincipal AccountPrincipal account,
            @RequestParam(required = false) Boolean subscribed) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(catalog.listForAccount(account.accountId(), subscribed));
    }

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

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> badRequest() {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(ProblemDetail.forStatus(HttpStatus.BAD_REQUEST));
    }
}
