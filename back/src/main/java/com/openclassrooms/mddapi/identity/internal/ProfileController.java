package com.openclassrooms.mddapi.identity.internal;

import com.openclassrooms.mddapi.identity.AccountPrincipal;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ProfileController {
    private final ProfileService profiles;

    ProfileController(ProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping("/api/me")
    ResponseEntity<?> current(@AuthenticationPrincipal AccountPrincipal principal) {
        var profile = profiles.find(principal.accountId());
        if (profile.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore())
                    .body(ProblemDetail.forStatus(HttpStatus.UNAUTHORIZED));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(profile.get());
    }
}
