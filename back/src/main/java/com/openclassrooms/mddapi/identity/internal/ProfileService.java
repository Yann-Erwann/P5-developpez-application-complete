package com.openclassrooms.mddapi.identity.internal;

import java.util.Optional;

import com.openclassrooms.mddapi.identity.AccountPrincipal;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Gère les modifications d’identité du membre et la preuve du mot de passe actuel. */
@Service
class ProfileService {
    private final AccountRepository accounts;

    private final PasswordEncoder encoder;

    /**
     * Associe la persistance des comptes à la stratégie de hachage du projet.
     * @param accounts dépôt des comptes
     * @param encoder vérification et hachage des mots de passe
     */
    ProfileService(AccountRepository accounts, PasswordEncoder encoder) {
        this.encoder = encoder;
        this.accounts = accounts;
    }

    /**
     * Retrouve le profil privé demandé.
     * @param accountId identifiant du titulaire
     * @return profil si le compte existe
     */
    Optional<AccountProfile> find(long accountId) {
        return accounts.findProfile(accountId);
    }

    /**
     * Valide les modifications et contrôle la version des identifiants avant de les enregistrer.
     * @param principal titulaire et version des identifiants de sa session
     * @param username nouveau nom public, ou {@code null} pour le conserver
     * @param email nouvelle adresse, ou {@code null} pour la conserver
     * @param currentPassword mot de passe à vérifier pour autoriser son remplacement
     * @param newPassword nouveau mot de passe, ou {@code null} pour le conserver
     * @return profil avec les données effectivement enregistrées
     * @throws ProfileUpdateRejected en cas de champs invalides, de session révoquée,
     *         de mot de passe incorrect ou d’identifiant indisponible
     */
    AccountProfile update(AccountPrincipal principal, String username, String email, String currentPassword, String newPassword) {
        if (username != null) username = Registration.trimIdentifier(username);
        if (email != null) email = Registration.trimIdentifier(email);
        if ((username != null && !Registration.validUsername(username)) || (email != null && !Registration.validEmail(email))
                || (newPassword == null) != (currentPassword == null)
                || (newPassword != null && !Registration.validPassword(newPassword))
                || (currentPassword != null && (currentPassword.isEmpty() || currentPassword.length() > 1024))) {
            throw new ProfileUpdateRejected(ProfileUpdateRejected.Reason.INVALID_INPUT);
        }
        String hash = null;
        long id = principal.accountId();
        long version = principal.credentialVersion();
        if (newPassword != null) {
            var previous = accounts.passwordHash(id, version)
                    .orElseThrow(() -> new ProfileUpdateRejected(ProfileUpdateRejected.Reason.STALE_SESSION));
            if (!encoder.matches(currentPassword, previous)) {
                throw new ProfileUpdateRejected(ProfileUpdateRejected.Reason.INCORRECT_PASSWORD);
            }
            hash = encoder.encode(newPassword);
        }
        try {
            return accounts.update(id, version, username, email, hash)
                    .orElseThrow(() -> new ProfileUpdateRejected(ProfileUpdateRejected.Reason.STALE_SESSION));
        } catch (DuplicateKeyException taken) {
            throw new ProfileUpdateRejected(ProfileUpdateRejected.Reason.IDENTIFIER_TAKEN);
        }
    }
}
