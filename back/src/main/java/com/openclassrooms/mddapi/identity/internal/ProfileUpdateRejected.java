package com.openclassrooms.mddapi.identity.internal;

/** Motif fonctionnel du refus d'une modification de profil, utilisable par l'adaptateur HTTP. */
final class ProfileUpdateRejected extends RuntimeException {
    /** Cause de l'échec, indépendante du protocole employé par l'appelant. */
    enum Reason {
        /** La demande enfreint les règles de forme ou de combinaison des champs. */
        INVALID_INPUT,
        /** Le compte ou la version des identifiants de la session a changé. */
        STALE_SESSION,
        /** La preuve de connaissance du mot de passe actuel a échoué. */
        INCORRECT_PASSWORD,
        /** Le nom public ou l'adresse demandée est déjà attribué à un autre compte. */
        IDENTIFIER_TAKEN
    }

    /** Motif à traduire dans la réponse au titulaire. */
    final Reason reason;

    /**
     * Signale le refus sans conserver les données du formulaire.
     * @param reason règle qui a empêché la modification
     */
    ProfileUpdateRejected(Reason reason) {
        this.reason = reason;
    }
}
