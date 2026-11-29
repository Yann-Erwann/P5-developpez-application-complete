package com.openclassrooms.mddapi.topics;

import java.util.List;

/** Lecture des abonnements dont le fil a besoin pour sélectionner les publications. */
public interface FollowedTopics {
    /**
     * Recherche les thèmes suivis par un compte.
     * @param accountId identifiant du membre
     * @return identifiants des thèmes suivis, sans ordre garanti, ou liste vide
     */
    List<Long> idsForAccount(long accountId);
}
