package com.openclassrooms.mddapi.identity.internal;

import java.io.IOException;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.openclassrooms.mddapi.identity.AccountPrincipal;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/me")
class ProfileController {
    private final ProfileService profiles;

    private final IdentityRequestBody reader;
    private final SecurityContextLogoutHandler logout;

    ProfileController(ProfileService profiles, ObjectMapper json, SecurityContextLogoutHandler logout) {
        this.reader = new IdentityRequestBody(json);
        this.logout = logout;
        this.profiles = profiles;
    }

    @GetMapping
    ResponseEntity<?> current(@AuthenticationPrincipal AccountPrincipal principal) {
        var profile = profiles.find(principal.accountId());
        if (profile.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore())
                    .body(ProblemDetail.forStatus(HttpStatus.UNAUTHORIZED));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(profile.get());
    }

    @PatchMapping
    ResponseEntity<AccountProfile> update(@AuthenticationPrincipal AccountPrincipal principal, Authentication authentication,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        var body = reader.readFields(request, Set.of("username", "email", "newPassword", "currentPassword"), 1);
        var updated = profiles.update(principal, body.path("username").textValue(), body.path("email").textValue(),
                body.path("currentPassword").textValue(), body.path("newPassword").textValue());
        if (body.has("newPassword")) logout.logout(request, response, authentication);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(updated);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ProblemDetail> invalidUpdate(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).cacheControl(CacheControl.noStore())
                .body(ProblemDetail.forStatus(error.getStatusCode()));
    }
}
