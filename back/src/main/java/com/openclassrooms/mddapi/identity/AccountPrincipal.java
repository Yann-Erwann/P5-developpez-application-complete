package com.openclassrooms.mddapi.identity;

/** Identité du membre portée par la session et utilisée par les modules de MDD. */
public interface AccountPrincipal {
    /**
     * Identifie le titulaire dans les règles de propriété et d’abonnement.
     * @return identifiant stable du compte en base
     */
    long accountId();
    /**
     * Fournit la version des identifiants au moment de la connexion.
     * @return version à comparer à celle du compte pour détecter une session révoquée
     */
    long credentialVersion();
}
