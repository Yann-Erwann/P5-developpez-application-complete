package com.openclassrooms.mddapi.identity.internal;

import java.io.IOException;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class RegistrationController {
    private final RegistrationService registration;
    private final IdentityRequestBody reader;
    private final RegistrationAttempts attempts;

    RegistrationController(RegistrationService registration, ObjectMapper json, RegistrationAttempts attempts) {
        this.registration = registration;
        this.attempts = attempts;
        reader = new IdentityRequestBody(json);
    }

    @PostMapping("/api/users")
    @ResponseStatus(HttpStatus.CREATED)
    RegistrationService.CreatedAccount register(HttpServletRequest request, HttpServletResponse response) throws IOException {
        var body = reader.read(request, "username", "email", "password");
        var form = Registration.validate(body.get("username").textValue(), body.get("email").textValue(),
                body.get("password").textValue()).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        var session = request.getSession(false);
        if (session == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        long retryAfter = attempts.reserveOrRetryAfterSeconds(session.getId(), request.getRemoteAddr());
        if (retryAfter > 0) {
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfter));
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        return registration.register(form).orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ProblemDetail> problem(ResponseStatusException error) {
        var status = error.getStatusCode();
        var response = ResponseEntity.status(status).cacheControl(CacheControl.noStore());
        var problem = ProblemDetail.forStatus(status);
        if (status.equals(HttpStatus.CONFLICT)) {
            problem.setTitle("Identifiant indisponible");
        }
        return response.body(problem);
    }
}
