package com.openclassrooms.mddapi.topics.internal;

import java.sql.Types;
import java.util.List;

import com.openclassrooms.mddapi.topics.FollowedTopics;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Lit les thèmes et persiste la relation entre le membre et les thèmes qu’il suit. */
@Repository
class TopicRepository implements FollowedTopics {

    private final JdbcClient jdbc;

    /**
     * Ouvre l’accès aux tables du catalogue et des abonnements.
     * @param jdbc client SQL participant aux transactions du catalogue
     */
    TopicRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** {@inheritDoc} */
    @Override
    public List<Long> idsForAccount(long accountId) {
        return jdbc.sql("SELECT topic_id FROM mdd_subscription WHERE account_id = ?")
                .param(accountId).query(Long.class).list();
    }

    /**
     * Prend un verrou partagé sur le thème pendant la transaction de modification de l’abonnement.
     * @param topicId identifiant du thème ciblé
     * @return vrai si la ligne existe et a été verrouillée
     */
    boolean lockExistingTopic(long topicId) {
        return jdbc.sql("SELECT id FROM mdd_topic WHERE id = ? FOR SHARE")
                .param(topicId).query(Long.class).optional().isPresent();
    }

    /**
     * Insère l’abonnement et accepte une relation déjà présente.
     * @param accountId identifiant du membre
     * @param topicId identifiant du thème existant
     */
    void subscribe(long accountId, long topicId) {
        jdbc.sql("""
                INSERT INTO mdd_subscription (account_id, topic_id) VALUES (:account, :topic)
                ON DUPLICATE KEY UPDATE topic_id = :topic
                """)
            .param("account", accountId).param("topic", topicId).update();
    }

    /**
     * Supprime l’abonnement s’il existe.
     * @param accountId identifiant du membre
     * @param topicId identifiant du thème
     */
    void unsubscribe(long accountId, long topicId) {
        jdbc.sql("DELETE FROM mdd_subscription WHERE account_id = ? AND topic_id = ?")
                .param(accountId).param(topicId).update();
    }

    /**
     * Lit les thèmes et détermine pour chacun si le membre le suit.
     * @param accountId identifiant du membre utilisé pour la jointure
     * @param subscribed filtre sur l’état d’abonnement, ou nul pour inclure tous les thèmes
     * @return thèmes par identifiant croissant
     */
    List<TopicSummary> listForAccount(long accountId, Boolean subscribed) {
        return jdbc.sql("""
                        SELECT t.id, t.name, t.description, s.account_id IS NOT NULL AS subscribed
                        FROM mdd_topic t
                        LEFT JOIN mdd_subscription s ON s.topic_id = t.id AND s.account_id = :accountId
                        WHERE :subscribed IS NULL OR (s.account_id IS NOT NULL) = :subscribed
                        ORDER BY t.id ASC
                        """)
                .param("accountId", accountId)
                .param("subscribed", subscribed, Types.BOOLEAN)
                .query((row, rowNumber) -> new TopicSummary(
                        row.getLong("id"),
                        row.getString("name"),
                        row.getString("description"),
                        row.getBoolean("subscribed")))
                .list();
    }
}
