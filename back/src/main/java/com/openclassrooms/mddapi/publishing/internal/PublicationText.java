package com.openclassrooms.mddapi.publishing.internal;

import com.fasterxml.jackson.databind.JsonNode;

/** Applique aux titres et corps de publication les règles de texte communes aux articles et commentaires. */
final class PublicationText {
    /** Longueur maximale d’un corps d’article ou de commentaire, en points de code Unicode. */
    static final int MAX_BODY_LENGTH = 10_000;

    /** Réserve les règles de validation aux opérations statiques de cette classe. */
    private PublicationText() {}

    /**
     * Retire les espaces de bord puis vérifie la longueur en points de code Unicode.
     * @param field valeur JSON à lire
     * @param maxLength nombre maximal de points de code après nettoyage
     * @return texte nettoyé, ou nul si le champ est non textuel, vide ou trop long
     */
    static String read(JsonNode field, int maxLength) {
        if (!field.isTextual()) {
            return null;
        }
        String value = field.textValue();
        int start = 0;
        int end = value.length();
        while (start < end && isSpace(value.charAt(start))) start++;
        while (end > start && isSpace(value.charAt(end - 1))) end--;
        String stripped = value.substring(start, end);
        return !stripped.isEmpty() && stripped.codePointCount(0, stripped.length()) <= maxLength ? stripped : null;
    }

    /**
     * Reconnaît les séparateurs ignorés en bord de texte, y compris l’espace insécable.
     * @param character caractère de bord à examiner
     * @return vrai si Java le classe comme blanc ou comme séparateur d’espace Unicode
     */
    private static boolean isSpace(char character) {
        return Character.isWhitespace(character) || Character.isSpaceChar(character);
    }
}
