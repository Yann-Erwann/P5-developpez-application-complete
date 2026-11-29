package com.openclassrooms.mddapi.topics.internal;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Gère le catalogue personnalisé et les modifications d’abonnement du membre. */
@Service
class TopicCatalog {

    private final TopicRepository topics;

    /**
     * Relie le catalogue aux thèmes et aux abonnements persistés.
     * @param topics accès aux thèmes et à leurs abonnements
     */
    TopicCatalog(TopicRepository topics) {
        this.topics = topics;
    }

    /**
     * Consulte les thèmes en tenant compte des abonnements du membre.
     * @param accountId identifiant du compte
     * @param subscribed vrai pour les thèmes suivis, faux pour les autres, nul pour tous
     * @return thèmes triés par identifiant croissant
     */
    @Transactional(readOnly = true)
    List<TopicSummary> listForAccount(long accountId, Boolean subscribed) {
        return topics.listForAccount(accountId, subscribed);
    }

    /**
     * Fixe l’état d’un abonnement de manière idempotente, dans la transaction qui verrouille le thème.
     * @param accountId identifiant du membre
     * @param topicId identifiant du thème
     * @param subscribed vrai pour s’abonner, faux pour se désabonner
     * @return vrai si le thème existe, y compris lorsque l’état demandé est déjà atteint
     */
    @Transactional
    public boolean setSubscription(long accountId, long topicId, boolean subscribed) {
        if (!topics.lockExistingTopic(topicId)) {
            return false;
        }
        if (subscribed) {
            topics.subscribe(accountId, topicId);
        } else {
            topics.unsubscribe(accountId, topicId);
        }
        return true;
    }
}
