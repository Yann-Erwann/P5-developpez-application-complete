package com.openclassrooms.mddapi.identity.internal;

import java.sql.Types;
import java.util.Optional;

import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Accès SQL aux comptes et à l’espace d’unicité partagé par les noms publics et les courriels. */
@Repository
class AccountRepository {
    private final JdbcClient jdbc;

    /**
     * Utilise le client JDBC de la source de données MDD.
     * @param jdbc client participant aux transactions Spring
     */
    AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Recherche un compte par nom public ou courriel et écarte les correspondances ambiguës.
     * @param identifier identifiant présenté pour la connexion
     * @return données d’authentification si un seul compte correspond
     */
    Optional<LoginCredentials> findLoginCredentials(String identifier) {
        var matches = jdbc.sql("""
                SELECT id, password_hash, credential_version FROM mdd_account
                WHERE username = :identifier OR email = :identifier
                LIMIT 2
                """)
                .param("identifier", identifier)
                .query((row, number) -> new LoginCredentials(row.getLong("id"), row.getString("password_hash"),
                        row.getLong("credential_version")))
                .list();
        return matches.size() == 1 ? Optional.of(matches.getFirst()) : Optional.empty();
    }

    /**
     * Données transitoires utilisées pour vérifier un mot de passe lors de la connexion.
     * @param id identifiant du compte
     * @param passwordHash empreinte à comparer au mot de passe présenté
     * @param version version à enregistrer dans la session du membre
     */
    record LoginCredentials(long id, String passwordHash, long version) {
        /**
         * Omet l’empreinte du mot de passe dans la représentation textuelle.
         * @return libellé fixe expurgé
         */
        @Override
        public String toString() {
            return "LoginCredentials[redacted]";
        }
    }

    Optional<AccountProfile> findProfile(long accountId) {
        return jdbc.sql("SELECT id, email, username FROM mdd_account WHERE id = :accountId")
                .param("accountId", accountId)
                .query(AccountProfile.class)
                .optional();
    }

    @Transactional
    public Optional<Long> insertIfAvailable(String username, String email, String hash) {
        lockIdentifiers();
        if (identifiersTaken(username, email, null)) {
            return Optional.empty();
        }
        var key = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO mdd_account (username, email, password_hash) VALUES (:username, :email, :hash)")
            .param("username", username).param("email", email).param("hash", hash)
            .update(key, "id");
        Number id = key.getKey();
        if (id == null) {
            throw new DataRetrievalFailureException("Account insert returned no generated id");
        }
        return Optional.of(id.longValue());
    }

    private void lockIdentifiers() {
        jdbc.sql("SELECT id FROM mdd_registration_lock WHERE id = 1 FOR UPDATE").query(Integer.class).single();
    }

    private boolean identifiersTaken(String username, String email, Long owner) {
        return jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM mdd_account
                WHERE (:owner IS NULL OR id <> :owner)
                  AND (username IN (:username, :email) OR email IN (:username, :email)))
                """)
            .param("owner", owner, Types.BIGINT).param("username", username).param("email", email)
            .query(Boolean.class).single();
    }

    boolean hasCredentialVersion(long id, long version) {
        return jdbc.sql("SELECT EXISTS(SELECT 1 FROM mdd_account WHERE id = ? AND credential_version = ?)")
                .param(id).param(version).query(Boolean.class).single();
    }

    Optional<String> passwordHash(long id, long version) {
        return jdbc.sql("SELECT password_hash FROM mdd_account WHERE id = ? AND credential_version = ?")
                .param(id).param(version).query(String.class).optional();
    }

    @Transactional
    public Optional<AccountProfile> update(long id, long version, String username, String email, String newHash) {
        lockIdentifiers();
        var owned = jdbc.sql("SELECT id, email, username FROM mdd_account WHERE id = ? AND credential_version = ? FOR UPDATE")
                .param(id).param(version).query(AccountProfile.class).optional();
        if (owned.isEmpty()) return Optional.empty();
        var current = owned.get();
        var updated = new AccountProfile(id, email == null ? current.email() : email,
                username == null ? current.username() : username);
        if (identifiersTaken(updated.username(), updated.email(), id)) {
            throw new DuplicateKeyException("Login identifier already in use");
        }
        jdbc.sql("""
                UPDATE mdd_account SET username = :username, email = :email,
                    password_hash = COALESCE(:hash, password_hash), credential_version = credential_version + :increment
                WHERE id = :id
                """)
            .param("username", updated.username()).param("email", updated.email()).param("hash", newHash, Types.VARCHAR)
            .param("increment", newHash == null ? 0 : 1).param("id", id).update();
        return Optional.of(updated);
    }
}
