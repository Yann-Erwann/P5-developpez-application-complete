package com.openclassrooms.mddapi.publishing.internal;

import java.util.Optional;
import com.fasterxml.jackson.databind.JsonNode;

record ArticleDraft(long topicId, String title, String body) {
    static Optional<ArticleDraft> from(JsonNode object) {
        var topic = object.path("topicId");
        if (object.size() != 3 || !topic.isIntegralNumber() || !topic.canConvertToLong() || topic.asLong() < 1) {
            return Optional.empty();
        }
        String title = PublicationText.read(object.path("title"), 255);
        String body = PublicationText.read(object.path("body"), PublicationText.MAX_BODY_LENGTH);
        if (title == null || body == null) {
            return Optional.empty();
        }
        return Optional.of(new ArticleDraft(topic.asLong(), title, body));
    }
}
