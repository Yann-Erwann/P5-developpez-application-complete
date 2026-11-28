package com.openclassrooms.mddapi.publishing.internal;

import java.util.Optional;
import java.util.OptionalLong;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ArticleService {
    private final ArticleRepository articles;

    ArticleService(ArticleRepository articles) {
        this.articles = articles;
    }

    static final class CommentRateLimitExceeded extends RuntimeException {}

    @Transactional
    public OptionalLong publish(long authorId, ArticleDraft draft) {
        return articles.publish(authorId, draft);
    }

    @Transactional(readOnly = true)
    public Optional<ArticleDetail> find(long id, Long afterComment) {
        return articles.find(id, afterComment);
    }

    @Transactional
    public Optional<ArticleDetail.Comment> comment(long articleId, long authorId, String body) {
        if (!articles.canPostComment(authorId)) throw new CommentRateLimitExceeded();
        return articles.addComment(articleId, authorId, body);
    }
}
