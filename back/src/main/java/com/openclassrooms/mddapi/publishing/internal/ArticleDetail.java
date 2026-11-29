package com.openclassrooms.mddapi.publishing.internal;

import java.time.Instant;
import java.util.List;
import com.openclassrooms.mddapi.publishing.PublishedArticles.Author;
import com.openclassrooms.mddapi.publishing.PublishedArticles.Topic;

/**
 * Article complet accompagné d’une page de sa discussion.
 * @param id identifiant de l’article
 * @param topic thème de publication
 * @param title titre de l’article
 * @param body texte intégral
 * @param author auteur public de l’article
 * @param createdAt instant de publication
 * @param comments commentaires par date croissante puis par identifiant croissant
 * @param nextCommentCursor identifiant du dernier commentaire visible si une autre page existe, sinon nul
 */
record ArticleDetail(long id, Topic topic, String title, String body, Author author, Instant createdAt,
        List<Comment> comments, Long nextCommentCursor) {
    /** Nombre maximal de commentaires renvoyés avec l’article. */
    static final int COMMENTS_PER_PAGE = 20;
    /**
     * Commentaire visible dans la discussion.
     * @param id identifiant du commentaire, utilisable comme curseur pour la suite
     * @param body texte du commentaire
     * @param author auteur public du commentaire
     * @param createdAt instant de publication
     */
    record Comment(long id, String body, Author author, Instant createdAt) {}
}
