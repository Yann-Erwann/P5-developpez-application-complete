package com.openclassrooms.mddapi.identity.internal;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;

/** Compte, dans l’instance de l’API, les requêtes admises par client et par groupe sur cinq minutes. */
final class RequestBudget {
    private static final Duration WINDOW = Duration.ofMinutes(5);
    private final Ticker ticker;
    private final int clientLimit;
    private final int groupLimit;
    private final Cache<String, Usage> byClient;
    private final Cache<String, Usage> byGroup;

    /**
     * Configure deux plafonds appliqués dans une même réservation.
     * @param ticker horloge monotone pour le calcul de la fenêtre
     * @param clientLimit nombre maximal de requêtes par clé de client
     * @param groupLimit nombre maximal de requêtes par clé de groupe
     */
    RequestBudget(Ticker ticker, int clientLimit, int groupLimit) {
        this.clientLimit = clientLimit;
        this.groupLimit = groupLimit;
        this.ticker = ticker;
        byClient = counters(ticker);
        byGroup = counters(ticker);
    }

    /**
     * Crée un cache borné dont les compteurs expirent après une fenêtre sans écriture.
     * @param ticker horloge monotone commune au calcul des quotas
     * @return cache indépendant pour les clés d’un même niveau de quota
     */
    private static Cache<String, Usage> counters(Ticker ticker) {
        return Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(WINDOW).ticker(ticker).build();
    }

    /**
     * Consomme une place dans chaque quota si les deux disposent encore de capacité.
     * @param clientKey clé individuelle, telle que l’identifiant de session ou l’adresse du pair
     * @param groupKey clé partagée, telle que l’adresse du pair ou le groupe de toutes les créations
     * @return zéro si la requête est admise, sinon le délai en secondes arrondi à l’entier supérieur
     */
    synchronized long reserveOrRetryAfterSeconds(String clientKey, String groupKey) {
        long now = ticker.read();
        Usage client = currentUsage(byClient, clientKey, now);
        Usage group = currentUsage(byGroup, groupKey, now);
        long wait = Math.max(client.remainingIfFull(clientLimit, now), group.remainingIfFull(groupLimit, now));
        if (wait > 0) {
            return Math.ceilDiv(wait, TimeUnit.SECONDS.toNanos(1));
        }
        byClient.put(clientKey, client.increment());
        byGroup.put(groupKey, group.increment());
        return 0;
    }

    /**
     * Retourne l’usage de la fenêtre en cours ou initialise une nouvelle fenêtre vide.
     * @param counters cache du quota individuel ou collectif
     * @param key clé de la session, du pair réseau ou de l’instance
     * @param now instant monotone en nanosecondes
     * @return compteur à utiliser pour prendre la décision d’admission
     */
    private static Usage currentUsage(Cache<String, Usage> counters, String key, long now) {
        Usage usage = counters.getIfPresent(key);
        return usage == null || now - usage.start >= WINDOW.toNanos() ? new Usage(now, 0) : usage;
    }

    /**
     * Nombre de requêtes admises pour une clé depuis le début de sa fenêtre.
     * @param start instant d’ouverture de la fenêtre en nanosecondes sur l’horloge monotone
     * @param count nombre de réservations accordées dans cette fenêtre
     */
    private record Usage(long start, int count) {
        /**
         * Calcule la durée de blocage pour une fenêtre encore en cours.
         * @param maximum plafond de réservations pour la clé
         * @param now instant monotone courant en nanosecondes
         * @return nanosecondes restantes avant la prochaine fenêtre si le plafond est atteint, sinon zéro
         */
        long remainingIfFull(int maximum, long now) {
            return count >= maximum ? WINDOW.toNanos() - (now - start) : 0;
        }

        /**
         * Comptabilise une requête admise en conservant le début de la fenêtre.
         * @return nouvel état du compteur après la réservation
         */
        Usage increment() {
            return new Usage(start, count + 1);
        }
    }
}
