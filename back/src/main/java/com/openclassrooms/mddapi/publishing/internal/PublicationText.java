package com.openclassrooms.mddapi.publishing.internal;

import com.fasterxml.jackson.databind.JsonNode;

final class PublicationText {
    static final int MAX_BODY_LENGTH = 10_000;

    private PublicationText() {}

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

    private static boolean isSpace(char character) {
        return Character.isWhitespace(character) || Character.isSpaceChar(character);
    }
}
