package com.openclassrooms.mddapi.feed.internal;

import java.util.List;

import com.openclassrooms.mddapi.publishing.PublishedArticles;
import com.openclassrooms.mddapi.topics.FollowedTopics;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Assemble les abonnements et les publications visibles dans le fil d’un membre. */
@Service
class ArticleFeed {
    /** Dernier indice de page que le client peut demander. */
    static final int LAST_PAGE = 99;

    /**
     * Page du fil et indication de navigation.
     * @param items résumés renvoyés dans l’ordre demandé
     * @param page indice de page à partir de zéro
     * @param size taille de page demandée
     * @param hasNext vrai si des articles restent accessibles sur la page suivante
     */
    record Page(List<PublishedArticles.Summary> items, int page, int size, boolean hasNext) {}

    private final FollowedTopics subscriptions;
    private final PublishedArticles articles;

    /**
     * Relie les deux contrats de lecture nécessaires au fil.
     * @param subscriptions accès aux identifiants des thèmes suivis
     * @param articles accès aux publications de ces thèmes
     */
    ArticleFeed(FollowedTopics subscriptions, PublishedArticles articles) {
        this.subscriptions = subscriptions;
        this.articles = articles;
    }

    /**
     * Lit une page et un résumé supplémentaire pour déterminer si le client peut poursuivre.
     * @param accountId identifiant du membre dont les abonnements définissent le fil
     * @param oldestFirst vrai pour lire les articles du plus ancien au plus récent
     * @param page indice validé, de zéro à {@link #LAST_PAGE}
     * @param size nombre maximal de résumés visibles, de 1 à 50
     * @return page du membre, éventuellement vide
     */
    @Transactional(readOnly = true)
    public Page forAccount(long accountId, boolean oldestFirst, int page, int size) {
        var items = articles.forTopics(subscriptions.idsForAccount(accountId), oldestFirst, (long) page * size, size + 1);
        boolean hasNext = items.size() > size;
        return new Page(hasNext ? items.subList(0, size) : items, page, size, hasNext && page < LAST_PAGE);
    }
}
