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

    /**
     * Charge les seules données consultables dans le profil.
     * @param accountId identifiant du titulaire
     * @return profil si le compte existe
     */
    Optional<AccountProfile> findProfile(long accountId) {
        return jdbc.sql("SELECT id, email, username FROM mdd_account WHERE id = :accountId")
                .param("accountId", accountId)
                .query(AccountProfile.class)
                .optional();
    }

    /**
     * Réserve le nom et le courriel sous le verrou commun avant d’insérer le compte.
     * @param username nom public normalisé
     * @param email adresse de connexion normalisée
     * @param hash empreinte du mot de passe
     * @return identifiant généré, ou résultat vide si un identifiant est déjà attribué
     * @throws DataRetrievalFailureException si la base ne restitue pas l’identifiant généré
     */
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

    /**
     * Verrouille la ligne commune aux inscriptions et modifications de profil jusqu’à la fin de la transaction.
     * L’appelant vérifie ensuite l’unicité croisée du nom et du courriel avant l’écriture.
     */
    private void lockIdentifiers() {
        jdbc.sql("SELECT id FROM mdd_registration_lock WHERE id = 1 FOR UPDATE").query(Integer.class).single();
    }

    /**
     * Détecte un conflit entre les identifiants proposés et l’un des deux champs d’un autre compte.
     * @param username nom public proposé
     * @param email adresse proposée
     * @param owner identifiant du compte à exclure lors d’une modification, ou {@code null} à la création
     * @return vrai si l’un des identifiants est déjà attribué à un compte concerné
     */
    private boolean identifiersTaken(String username, String email, Long owner) {
        return jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM mdd_account
                WHERE (:owner IS NULL OR id <> :owner)
                  AND (username IN (:username, :email) OR email IN (:username, :email)))
                """)
            .param("owner", owner, Types.BIGINT).param("username", username).param("email", email)
            .query(Boolean.class).single();
    }

    /**
     * Vérifie la validité d’une version d’identifiants conservée en session.
     * @param id identifiant du membre
     * @param version version connue de la session
     * @return vrai si le compte existe encore avec cette version
     */
    boolean hasCredentialVersion(long id, long version) {
        return jdbc.sql("SELECT EXISTS(SELECT 1 FROM mdd_account WHERE id = ? AND credential_version = ?)")
                .param(id).param(version).query(Boolean.class).single();
    }

    /**
     * Recherche l’empreinte correspondant à la version portée par la session.
     * @param id identifiant du titulaire
     * @param version version attendue
     * @return empreinte actuelle si la version correspond
     */
    Optional<String> passwordHash(long id, long version) {
        return jdbc.sql("SELECT password_hash FROM mdd_account WHERE id = ? AND credential_version = ?")
                .param(id).param(version).query(String.class).optional();
    }

    /**
     * Met à jour le profil sous verrou et incrémente la version des identifiants en cas de nouveau mot de passe.
     * @param id identifiant du titulaire
     * @param version version attendue des identifiants
     * @param username nouveau nom, ou {@code null} pour garder le nom actuel
     * @param email nouvelle adresse, ou {@code null} pour garder l’adresse actuelle
     * @param newHash nouvelle empreinte, ou {@code null} pour garder le mot de passe
     * @return profil mis à jour, ou résultat vide si le compte ou la version a changé
     * @throws DuplicateKeyException si un identifiant est attribué à un autre compte
     */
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
