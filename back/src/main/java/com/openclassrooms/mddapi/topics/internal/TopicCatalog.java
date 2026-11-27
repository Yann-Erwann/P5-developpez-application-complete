package com.openclassrooms.mddapi.topics.internal;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TopicCatalog {

    private final TopicRepository topics;

    TopicCatalog(TopicRepository topics) {
        this.topics = topics;
    }

    @Transactional(readOnly = true)
    List<TopicSummary> listForAccount(long accountId, Boolean subscribed) {
        return topics.listForAccount(accountId, subscribed);
    }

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
