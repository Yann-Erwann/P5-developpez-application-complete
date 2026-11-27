package com.openclassrooms.mddapi.identity.internal;

import java.io.Serial;
import java.util.List;

import com.openclassrooms.mddapi.identity.AccountPrincipal;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
class AccountDetailsService implements UserDetailsService {
    private final JdbcClient jdbc;

    AccountDetailsService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UserDetails loadUserByUsername(String identifier) {
        var accounts = jdbc.sql("""
                SELECT id, password_hash FROM mdd_account
                WHERE username = :identifier OR email = :identifier
                LIMIT 2
                """)
            .param("identifier", identifier)
            .query((row, number) -> new Account(row.getLong("id"), row.getString("password_hash")))
            .list();
        if (accounts.size() != 1) {
            throw new UsernameNotFoundException("Unknown or ambiguous account");
        }
        return accounts.getFirst();
    }

    // Spring erases the password hash from User before persisting the security context.
    private static final class Account extends User implements AccountPrincipal {
        @Serial
        private static final long serialVersionUID = 1L;

        Account(long id, String hash) {
            super(Long.toString(id), hash, List.of());
        }

        @Override
        public long accountId() {
            return Long.parseLong(getUsername());
        }
    }
}
