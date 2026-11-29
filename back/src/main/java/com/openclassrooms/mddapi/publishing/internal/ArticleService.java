package com.openclassrooms.mddapi.publishing.internal;

import java.util.Optional;
import java.util.OptionalLong;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Délimite les transactions de publication, de lecture et de discussion des articles. */
@Service
class ArticleService {
    private static final int MAX_COMMENTS_PER_MINUTE = 10;
    private final ArticleRepository articles;

    /**
     * Relie les opérations de publication à leur stockage.
     * @param articles accès aux articles et aux commentaires
     */
    ArticleService(ArticleRepository articles) {
        this.articles = articles;
    }

    /** Indique que le membre a déjà publié le maximum de commentaires sur la dernière minute. */
    static final class CommentRateLimitExceeded extends RuntimeException {
        /** Signale au contrôleur que la publication doit être différée. */
        CommentRateLimitExceeded() {}
    }

    /**
     * Publie un article au nom du membre dans le thème demandé.
     * @param authorId identifiant du membre connecté
     * @param draft contenu validé par le contrôleur
     * @return identifiant créé, ou résultat vide si le thème est introuvable
     */
    @Transactional
    public OptionalLong publish(long authorId, ArticleDraft draft) {
        return articles.publish(authorId, draft);
    }

    /**
     * Lit l’article et la page de commentaires dans une même transaction.
     * @param id identifiant de l’article
     * @param afterComment identifiant du commentaire précédant la page, ou nul pour commencer
     * @return détail paginé, ou résultat vide si l’article est introuvable
     */
    @Transactional(readOnly = true)
    public Optional<ArticleDetail> find(long id, Long afterComment) {
        return articles.find(id, afterComment);
    }

    /**
     * Enregistre le commentaire dans la même transaction que le contrôle du quota du membre.
     * @param articleId identifiant de l’article commenté
     * @param authorId identifiant du membre connecté
     * @param body texte du commentaire validé
     * @return commentaire publié, ou résultat vide si l’article est introuvable
     * @throws CommentRateLimitExceeded si le quota du membre sur la dernière minute est atteint
     */
    @Transactional
    public Optional<ArticleDetail.Comment> comment(long articleId, long authorId, String body) {
        if (articles.hasReachedMinuteQuota(authorId, MAX_COMMENTS_PER_MINUTE)) throw new CommentRateLimitExceeded();
        return articles.addComment(articleId, authorId, body);
    }
}
