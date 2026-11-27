package com.openclassrooms.mddapi.identity.internal;

import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class AccountRepository {
    private final JdbcClient jdbc;

    AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<AccountProfile> findProfile(long accountId) {
        return jdbc.sql("SELECT id, email, username FROM mdd_account WHERE id = :accountId")
                .param("accountId", accountId)
                .query(AccountProfile.class)
                .optional();
    }

    @Transactional
    public Optional<Long> insertIfAvailable(String username, String email, String hash) {
        // All registration requests check both login fields after obtaining this transaction-scoped lock.
        jdbc.sql("SELECT id FROM mdd_registration_lock WHERE id = 1 FOR UPDATE").query(Integer.class).single();
        boolean taken = jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM mdd_account
                WHERE username IN (:username, :email) OR email IN (:username, :email))
                """)
            .param("username", username).param("email", email)
            .query(Boolean.class).single();
        if (taken) {
            return Optional.empty();
        }
        var key = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO mdd_account (username, email, password_hash) VALUES (:username, :email, :hash)")
            .param("username", username).param("email", email).param("hash", hash)
            .update(key, "id");
        return Optional.of(key.getKey().longValue());
    }
}
