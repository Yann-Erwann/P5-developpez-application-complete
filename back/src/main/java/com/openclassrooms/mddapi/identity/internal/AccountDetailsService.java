package com.openclassrooms.mddapi.identity.internal;

import java.io.Serial;
import java.util.List;

import com.openclassrooms.mddapi.identity.AccountPrincipal;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Adapte les identifiants de connexion du dépôt au principal utilisé par Spring Security. */
@Service
class AccountDetailsService implements UserDetailsService {
    private final AccountRepository accounts;

    /**
     * Configure la recherche par adresse de courriel ou par nom public.
     * @param accounts dépôt des comptes MDD
     */
    AccountDetailsService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    /**
     * Construit le principal de session à partir d’un identifiant unique.
     * @param identifier nom public ou adresse de courriel
     * @return principal contenant l’identifiant stable et la version du mot de passe
     * @throws UsernameNotFoundException si aucun compte unique ne correspond
     */
    @Override
    public UserDetails loadUserByUsername(String identifier) {
        var credentials = accounts.findLoginCredentials(identifier)
                .orElseThrow(() -> new UsernameNotFoundException("Unknown or ambiguous account"));
        return new Account(credentials.id(), credentials.passwordHash(), credentials.version());
    }

    /**
     * Principal conservé dans le contexte de sécurité des sessions JDBC.
     * Spring efface l’empreinte issue de la vérification avant de persister ce contexte.
     */
    private static final class Account extends User implements AccountPrincipal {
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Version des identifiants au moment de la connexion.
         * @serial sert à révoquer la session si le titulaire change son mot de passe
         */
        private final long credentialVersion;

        /**
         * Construit le principal avec l’identifiant stable comme nom Spring Security.
         * @param id identifiant numérique du compte
         * @param hash empreinte du mot de passe à vérifier lors de la connexion
         * @param credentialVersion version à conserver pour les contrôles ultérieurs de la session
         */
        Account(long id, String hash, long credentialVersion) {
            super(Long.toString(id), hash, List.of());
            this.credentialVersion = credentialVersion;
        }

        /**
         * {@inheritDoc}
         * @return version capturée lors de l’authentification
         */
        @Override
        public long credentialVersion() {
            return credentialVersion;
        }

        /**
         * {@inheritDoc}
         * @return identifiant numérique conservé dans le nom du principal Spring Security
         */
        @Override
        public long accountId() {
            return Long.parseLong(getUsername());
        }
    }
}
