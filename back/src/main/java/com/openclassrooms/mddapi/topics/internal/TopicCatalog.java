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
}
