package com.openclassrooms.mddapi.identity.internal;

import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
class RegistrationService {
    private final AccountRepository accounts;
    private final PasswordEncoder encoder;

    RegistrationService(AccountRepository accounts, PasswordEncoder encoder) {
        this.accounts = accounts;
        this.encoder = encoder;
    }

    Optional<CreatedAccount> register(Registration registration) {
        String hash = encoder.encode(registration.password());
        try {
            return accounts.insertIfAvailable(registration.username(), registration.email(), hash)
                    .map(id -> new CreatedAccount(id, registration.username()));
        } catch (DuplicateKeyException taken) {
            // A concurrent direct import can also claim an e-mail or username.
            return Optional.empty();
        }
    }

    record CreatedAccount(long id, String username) {}
}
