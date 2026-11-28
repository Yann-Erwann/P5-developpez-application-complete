# ADR-0001 · Organiser l’API Spring par métier dans un monolithe

| Statut | Date de consignation | Exigences concernées |
| --- | --- | --- |
| Appliquée au MVP | 2026-11-28 | ARCH-001, TECH-001 |

## Contexte et options

Le fil d’un membre combine ses abonnements et les articles publiés dans les thèmes suivis. Des services indépendants permettraient de déployer ces fonctions séparément, au prix d’appels réseau et de pannes partielles pour afficher une page. Dans une seule application, un classement global par contrôleurs, services et repositories rendrait les frontières métier plus difficiles à vérifier.

## Décision et conséquences

MDD livre une seule API Spring, organisée autour des modules métier `identity`, `topics`, `publishing` et `feed`. Le service du fil utilise les points d’entrée publics `FollowedTopics` et `PublishedArticles` dans une transaction de lecture. Les contrôleurs délèguent l’accès aux données aux services. L’équipe peut modifier une fonctionnalité dans son module et livre les modules ensemble. Un besoin de déploiement ou de dimensionnement indépendant justifierait de réexaminer ce choix. [Service du fil](../back/src/main/java/com/openclassrooms/mddapi/feed/internal/ArticleFeed.java)

## Vérification

Depuis `back/`, exécuter `mise exec -- sh mvnw -B -Dtest=ModuleArchitectureTests test`. Spring Modulith vérifie les frontières des modules et l’absence de cycles. ArchUnit recherche, dans les contrôleurs, les dépendances directes aux repositories et aux API de persistance. [Tests d’architecture](../back/src/test/java/com/openclassrooms/mddapi/architecture/ModuleArchitectureTests.java)
