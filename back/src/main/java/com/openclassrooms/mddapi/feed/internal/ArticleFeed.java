package com.openclassrooms.mddapi.feed.internal;

import java.util.List;

import com.openclassrooms.mddapi.publishing.PublishedArticles;
import com.openclassrooms.mddapi.topics.FollowedTopics;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ArticleFeed {
    static final int LAST_PAGE = 99;

    record Page(List<PublishedArticles.Summary> items, int page, int size, boolean hasNext) {}

    private final FollowedTopics subscriptions;
    private final PublishedArticles articles;

    ArticleFeed(FollowedTopics subscriptions, PublishedArticles articles) {
        this.subscriptions = subscriptions;
        this.articles = articles;
    }

    @Transactional(readOnly = true)
    public Page forAccount(long accountId, boolean oldestFirst, int page, int size) {
        var items = articles.forTopics(subscriptions.idsForAccount(accountId), oldestFirst, (long) page * size, size + 1);
        boolean hasNext = items.size() > size;
        return new Page(hasNext ? items.subList(0, size) : items, page, size, hasNext && page < LAST_PAGE);
    }
}
