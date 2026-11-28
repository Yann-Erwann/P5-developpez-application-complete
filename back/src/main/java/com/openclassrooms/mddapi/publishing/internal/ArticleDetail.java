package com.openclassrooms.mddapi.publishing.internal;

import java.time.Instant;
import java.util.List;
import com.openclassrooms.mddapi.publishing.PublishedArticles.Author;
import com.openclassrooms.mddapi.publishing.PublishedArticles.Topic;

record ArticleDetail(long id, Topic topic, String title, String body, Author author, Instant createdAt,
        List<Comment> comments) {
    record Comment(long id, String body, Author author, Instant createdAt) {}
}
