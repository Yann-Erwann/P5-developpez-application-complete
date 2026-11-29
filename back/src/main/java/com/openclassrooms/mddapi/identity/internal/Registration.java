package com.openclassrooms.mddapi.identity.internal;

import java.util.Optional;
import java.util.regex.Pattern;

import com.openclassrooms.mddapi.identity.PublicUsername;

/**
 * Données d’inscription dont les identifiants sont normalisés par {@link #validate}.
 * @param username nom public demandé
 * @param email adresse de connexion
 * @param password mot de passe reçu avant hachage
 */
record Registration(String username, String email, String password) {
    // Same e-mail syntax as Angular's Validators.email, including the 64-character local part.
    private static final Pattern EMAIL = Pattern.compile(
            "(?=.{1,64}@)[a-zA-Z0-9!#$%&'*+/=?^_\u0060{|}~-]+(?:\\.[a-zA-Z0-9!#$%&'*+/=?^_\u0060{|}~-]+)*"
            + "@[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*");
    private static final Pattern INVALID_USERNAME = Pattern.compile("[\\p{Cc}\\p{Cs}]");
    private static final Pattern UNPAIRED_SURROGATE = Pattern.compile("\\p{Cs}");
    private static final Pattern SPECIAL = Pattern.compile("[\\p{P}\\p{S}]");

    /**
     * Normalise les deux identifiants et vérifie les règles de création de compte.
     * @param username nom public saisi
     * @param email adresse de courriel saisie
     * @param password mot de passe conservé avec ses espaces
     * @return données validées si chacun des trois champs est accepté
     */
    static Optional<Registration> validate(String username, String email, String password) {
        username = trimIdentifier(username);
        email = trimIdentifier(email);
        if (!validUsername(username) || !validEmail(email) || !validPassword(password)) {
            return Optional.empty();
        }
        return Optional.of(new Registration(username, email, password));
    }

    /**
     * Retire les espaces de début et de fin reconnus par le navigateur ou le serveur.
     * @param value identifiant saisi
     * @return identifiant normalisé
     */
    static String trimIdentifier(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isIdentifierSpace(value.charAt(start))) {
            start++;
        }
        while (end > start && isIdentifierSpace(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    /**
     * Reconnaît les séparateurs retirés aux extrémités des identifiants, y compris U+FEFF.
     * @param c unité UTF-16 à examiner
     * @return vrai si le caractère fait partie des espaces éliminés lors de la normalisation
     */
    private static boolean isIdentifierSpace(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\uFEFF';
    }

    /**
     * Valide la longueur du nom et écarte les caractères de contrôle et de direction interdits.
     * @param username nom normalisé
     * @return vrai si le nom peut être choisi par un membre
     */
    static boolean validUsername(String username) {
        return !username.isEmpty() && username.codePointCount(0, username.length()) <= 64
                && !INVALID_USERNAME.matcher(username).find() && !PublicUsername.hasDirectionControls(username);
    }

    /**
     * Vérifie la syntaxe et la longueur de l’adresse selon les règles du formulaire.
     * @param email adresse normalisée
     * @return vrai si l’adresse peut servir d’identifiant
     */
    static boolean validEmail(String email) {
        return email.length() <= 254 && EMAIL.matcher(email).matches();
    }

    /**
     * Vérifie la longueur et la présence d’une majuscule, d’une minuscule, d’un chiffre et d’un signe.
     * @param password mot de passe tel que saisi
     * @return vrai si le mot de passe satisfait les règles d’inscription et de modification
     */
    static boolean validPassword(String password) {
        return password.length() <= 1024 && password.codePointCount(0, password.length()) >= 8
                && password.codePoints().anyMatch(Character::isDigit)
                && password.codePoints().anyMatch(c -> Character.getType(c) == Character.LOWERCASE_LETTER)
                && password.codePoints().anyMatch(c -> Character.getType(c) == Character.UPPERCASE_LETTER)
                && SPECIAL.matcher(password).find() && !UNPAIRED_SURROGATE.matcher(password).find();
    }

    /**
     * Omet les identifiants et le mot de passe de la représentation textuelle.
     * @return libellé fixe expurgé
     */
    @Override
    public String toString() {
        return "Registration[redacted]";
    }
}
