package com.openclassrooms.mddapi.identity.internal;

import java.util.Optional;

import org.springframework.stereotype.Service;

@Service
class ProfileService {
    private final AccountRepository accounts;

    ProfileService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    Optional<AccountProfile> find(long accountId) {
        return accounts.findProfile(accountId);
    }
}
