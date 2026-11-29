package com.openclassrooms.mddapi.publishing;

import java.time.Instant;
import java.util.List;

import com.openclassrooms.mddapi.identity.PublicUsername;

/** Accès en lecture aux résumés des articles publiés, utilisé pour composer le fil. */
public interface PublishedArticles {

    /**
     * Thème auquel appartient un article.
     * @param id identifiant du thème
     * @param name libellé du catalogue
     */
    record Topic(long id, String name) {}

    /**
     * Identité visible par les lecteurs d’un article ou d’un commentaire.
     * @param id identifiant du compte
     * @param username nom public affiché, dont les caractères de direction sont neutralisés
     */
    record Author(long id, String username) {
        /**
         * Prépare le nom public pour son affichage, y compris pour les anciens comptes.
         * @param id identifiant du compte
         * @param username nom public enregistré
         */
        public Author {
            username = PublicUsername.forDisplay(username);
        }
    }

    /**
     * Article tel qu’il apparaît dans le fil.
     * @param id identifiant du détail de l’article
     * @param title titre publié
     * @param excerpt extrait des 240 premiers caractères du corps, au plus
     * @param topic thème de publication
     * @param author auteur affiché
     * @param createdAt instant de publication
     */
    record Summary(long id, String title, String excerpt, Topic topic, Author author, Instant createdAt) {}

    /**
     * Lit les articles des thèmes indiqués, triés par date puis par identifiant dans le même sens.
     * @param topicIds identifiants des thèmes à inclure
     * @param oldestFirst vrai pour commencer par les plus anciens
     * @param offset nombre d’articles à ignorer, positif ou nul
     * @param limit nombre maximal de résumés à lire
     * @return résumés dans l’ordre demandé, ou liste vide si aucun thème ou article ne correspond
     */
    List<Summary> forTopics(List<Long> topicIds, boolean oldestFirst, long offset, int limit);
}
