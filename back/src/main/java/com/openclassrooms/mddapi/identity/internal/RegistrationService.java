package com.openclassrooms.mddapi.identity.internal;

import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Crée le compte après hachage du mot de passe et traite les identifiants déjà réservés. */
@Service
class RegistrationService {
    private final AccountRepository accounts;
    private final PasswordEncoder encoder;

    /**
     * Configure l’inscription avec la stratégie de hachage et la persistance des comptes.
     * @param accounts dépôt chargé de l’unicité des identifiants
     * @param encoder stratégie de hachage
     */
    RegistrationService(AccountRepository accounts, PasswordEncoder encoder) {
        this.accounts = accounts;
        this.encoder = encoder;
    }

    /**
     * Hache le mot de passe et tente de réserver le nom et le courriel du membre.
     * @param registration données d’inscription validées
     * @return identité publique créée, ou résultat vide si un identifiant est déjà utilisé
     */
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

    /**
     * Confirmation envoyée après la création du compte.
     * @param id identifiant stable du nouveau membre
     * @param username nom public enregistré
     */
    record CreatedAccount(long id, String username) {}
}
