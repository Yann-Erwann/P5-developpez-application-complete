package com.openclassrooms.mddapi.topics;

import java.util.List;

public interface FollowedTopics {
    List<Long> idsForAccount(long accountId);
}
