package com.openclassrooms.mddapi.feed.internal;

import java.time.Instant;
import java.util.List;

import com.openclassrooms.mddapi.publishing.PublishedArticles;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Vérifie la pagination du fil indépendamment du stockage des thèmes et des articles. */
class ArticleFeedTests {
    /** La dernière page masque le résumé supplémentaire et n’annonce aucune page inaccessible. */
    @Test
    void lastPageNeverAdvertisesAnInaccessiblePage() {
        var topic = new PublishedArticles.Topic(7, "Java");
        var author = new PublishedArticles.Author(1, "alice");
        var shown = new PublishedArticles.Summary(2, "Article récent", "", topic, author, Instant.EPOCH.plusSeconds(1));
        var extra = new PublishedArticles.Summary(1, "Article précédent", "", topic, author, Instant.EPOCH);
        var feed = new ArticleFeed(accountId -> {
            assertThat(accountId).isEqualTo(42);
            return List.of(topic.id());
        }, (topicIds, oldestFirst, offset, limit) -> {
            assertThat(topicIds).containsExactly(topic.id());
            assertThat(oldestFirst).isFalse();
            assertThat(offset).isEqualTo(ArticleFeed.LAST_PAGE);
            assertThat(limit).isEqualTo(2);
            return List.of(shown, extra);
        });

        var page = feed.forAccount(42, false, ArticleFeed.LAST_PAGE, 1);

        assertThat(page.items()).containsExactly(shown);
        assertThat(page.hasNext()).isFalse();
    }
}
