package com.openclassrooms.mddapi.publishing.internal;

import java.util.Optional;
import com.fasterxml.jackson.databind.JsonNode;

record ArticleDraft(long topicId, String title, String body) {
    static Optional<ArticleDraft> from(JsonNode object) {
        var topic = object.path("topicId");
        if (object.size() != 3 || !topic.isIntegralNumber() || !topic.canConvertToLong() || topic.asLong() < 1) {
            return Optional.empty();
        }
        String title = text(object.path("title"), 255);
        String body = text(object.path("body"), 10_000);
        if (title == null || body == null) {
            return Optional.empty();
        }
        return Optional.of(new ArticleDraft(topic.asLong(), title, body));
    }

    private static String text(JsonNode field, int maxLength) {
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
