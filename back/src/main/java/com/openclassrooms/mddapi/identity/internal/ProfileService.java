package com.openclassrooms.mddapi.identity.internal;

import java.util.Optional;

import com.openclassrooms.mddapi.identity.AccountPrincipal;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class ProfileService {
    private final AccountRepository accounts;

    private final PasswordEncoder encoder;

    ProfileService(AccountRepository accounts, PasswordEncoder encoder) {
        this.encoder = encoder;
        this.accounts = accounts;
    }

    Optional<AccountProfile> find(long accountId) {
        return accounts.findProfile(accountId);
    }

    AccountProfile update(AccountPrincipal principal, String username, String email, String currentPassword, String newPassword) {
        if (username != null) username = Registration.trimIdentifier(username);
        if (email != null) email = Registration.trimIdentifier(email);
        if ((username != null && !Registration.validUsername(username)) || (email != null && !Registration.validEmail(email))
                || (newPassword == null) != (currentPassword == null)
                || (newPassword != null && !Registration.validPassword(newPassword))
                || (currentPassword != null && (currentPassword.isEmpty() || currentPassword.length() > 1024))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String hash = null;
        long id = principal.accountId();
        long version = principal.credentialVersion();
        if (newPassword != null) {
            var previous = accounts.passwordHash(id, version)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
            if (!encoder.matches(currentPassword, previous)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
            }
            hash = encoder.encode(newPassword);
        }
        try {
            return accounts.update(id, version, username, email, hash)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        } catch (DuplicateKeyException taken) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }
}
