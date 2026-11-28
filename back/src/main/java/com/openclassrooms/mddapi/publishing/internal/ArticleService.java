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

    @Transactional
    public OptionalLong publish(long authorId, ArticleDraft draft) {
        return articles.publish(authorId, draft);
    }

    @Transactional(readOnly = true)
    public Optional<ArticleDetail> find(long id) {
        return articles.find(id);
    }

    @Transactional
    public Optional<ArticleDetail.Comment> comment(long articleId, long authorId, String body) {
        return articles.addComment(articleId, authorId, body);
    }
}
