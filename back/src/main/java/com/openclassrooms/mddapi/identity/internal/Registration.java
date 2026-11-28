package com.openclassrooms.mddapi.identity.internal;

import java.util.Optional;
import java.util.regex.Pattern;

import com.openclassrooms.mddapi.identity.PublicUsername;

record Registration(String username, String email, String password) {
    // Same e-mail syntax as Angular's Validators.email, including the 64-character local part.
    private static final Pattern EMAIL = Pattern.compile(
            "(?=.{1,64}@)[a-zA-Z0-9!#$%&'*+/=?^_\u0060{|}~-]+(?:\\.[a-zA-Z0-9!#$%&'*+/=?^_\u0060{|}~-]+)*"
            + "@[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*");
    private static final Pattern INVALID_USERNAME = Pattern.compile("[\\p{Cc}\\p{Cs}]");
    private static final Pattern UNPAIRED_SURROGATE = Pattern.compile("\\p{Cs}");
    private static final Pattern SPECIAL = Pattern.compile("[\\p{P}\\p{S}]");

    static Optional<Registration> validate(String username, String email, String password) {
        username = trimIdentifier(username);
        email = trimIdentifier(email);
        if (!validUsername(username) || !validEmail(email) || !validPassword(password)) {
            return Optional.empty();
        }
        return Optional.of(new Registration(username, email, password));
    }

    // Match whitespace stripped by either the browser or the Java login filter.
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

    private static boolean isIdentifierSpace(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\uFEFF';
    }

    static boolean validUsername(String username) {
        return !username.isEmpty() && username.codePointCount(0, username.length()) <= 64
                && !INVALID_USERNAME.matcher(username).find() && !PublicUsername.hasDirectionControls(username);
    }

    static boolean validEmail(String email) {
        return email.length() <= 254 && EMAIL.matcher(email).matches();
    }

    static boolean validPassword(String password) {
        return password.length() <= 1024 && password.codePointCount(0, password.length()) >= 8
                && password.codePoints().anyMatch(Character::isDigit)
                && password.codePoints().anyMatch(c -> Character.getType(c) == Character.LOWERCASE_LETTER)
                && password.codePoints().anyMatch(c -> Character.getType(c) == Character.UPPERCASE_LETTER)
                && SPECIAL.matcher(password).find() && !UNPAIRED_SURROGATE.matcher(password).find();
    }

    @Override
    public String toString() {
        return "Registration[redacted]";
    }
}
