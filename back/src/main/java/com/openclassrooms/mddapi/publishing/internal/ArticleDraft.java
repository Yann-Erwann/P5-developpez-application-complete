package com.openclassrooms.mddapi.publishing.internal;

import java.util.Optional;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Contenu d’une demande de publication après validation.
 * @param topicId identifiant positif du thème
 * @param title titre normalisé
 * @param body contenu normalisé
 */
record ArticleDraft(long topicId, String title, String body) {
    /**
     * Contrôle les trois champs du JSON et les longueurs du titre et du corps.
     * @param object objet JSON reçu pour la création d’un article
     * @return demande valide ou résultat vide si un champ manque, est inattendu ou invalide
     */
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
