package com.openclassrooms.mddapi.identity;

import java.util.regex.Pattern;

/** Règles de présentation des noms publics qui peuvent apparaître dans un article ou un commentaire. */
public final class PublicUsername {
    private static final Pattern DIRECTION_CONTROLS = Pattern.compile(
            "[\\x{061C}\\x{200E}\\x{200F}\\x{202A}-\\x{202E}\\x{2066}-\\x{206F}]");

    /** Réserve ces règles communes aux appels statiques de validation et d’affichage. */
    private PublicUsername() {}

    /**
     * Détecte les caractères Unicode susceptibles de modifier le sens de lecture du nom.
     * @param username nom à valider
     * @return vrai si le nom contient un contrôle directionnel interdit
     */
    public static boolean hasDirectionControls(String username) {
        return DIRECTION_CONTROLS.matcher(username).find();
    }

    /**
     * Remplace chaque contrôle directionnel par le caractère de remplacement Unicode.
     * @param username nom enregistré, y compris par une ancienne version de l’application
     * @return nom destiné à l’affichage
     */
    public static String forDisplay(String username) {
        return DIRECTION_CONTROLS.matcher(username).replaceAll("�");
    }
}
