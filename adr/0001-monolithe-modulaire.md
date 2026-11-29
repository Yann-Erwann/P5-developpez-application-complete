# ADR-0001 · Organiser l’API Spring par métier dans un monolithe

| Statut | Date de consignation | Exigences concernées |
| --- | --- | --- |
| Appliquée au MVP | 2026-11-28 | ARCH-001, TECH-001 |

## Contexte et options

Le fil d’un membre combine ses abonnements et les articles publiés dans les thèmes suivis. Des services indépendants permettraient de déployer ces fonctions séparément, au prix d’appels réseau et de pannes partielles pour afficher une page. Dans une seule application, un classement global par contrôleurs, services et repositories rendrait les frontières métier plus difficiles à vérifier.

## Décision et conséquences

MDD livre une seule API Spring, organisée autour des modules métier `identity`, `topics`, `publishing` et `feed`. Le service du fil utilise les points d’entrée publics `FollowedTopics` et `PublishedArticles` dans une transaction de lecture. Les contrôleurs délèguent l’accès aux données aux services. L’équipe peut modifier une fonctionnalité dans son module et livre les modules ensemble. Un besoin de déploiement ou de dimensionnement indépendant justifierait de réexaminer ce choix. [Service du fil](../back/src/main/java/com/openclassrooms/mddapi/feed/internal/ArticleFeed.java)

## Vérification

Les principes SOLID se vérifient sur les responsabilités qui changent indépendamment.

| Principe | Application dans MDD |
| --- | --- |
| Responsabilité unique | Le service de profil décide si une modification est recevable. Le contrôleur traduit le motif de refus en réponse HTTP. Le service de publication fixe le quota de commentaires et le repository sérialise les écritures en base. [Profil](../back/src/main/java/com/openclassrooms/mddapi/identity/internal/ProfileService.java) · [Publication](../back/src/main/java/com/openclassrooms/mddapi/publishing/internal/ArticleService.java) |
| Ouvert/fermé | Une autre source de résumés d’articles peut implémenter `PublishedArticles` en conservant la pagination du fil. [Contrat de lecture](../back/src/main/java/com/openclassrooms/mddapi/publishing/PublishedArticles.java) |
| Substitution de Liskov | L’implémentation JDBC respecte l’ordre par date puis par identifiant, le décalage et la limite décrits dans le contrat. Les tests HTTP exercent ces règles sur MySQL. [Tests du fil sur MySQL](../back/src/test/java/com/openclassrooms/mddapi/api/FeedApiTests.java) |
| Ségrégation des interfaces | Le fil demande uniquement les identifiants des thèmes suivis et les résumés des articles. Les opérations de publication et de gestion des abonnements restent internes à leurs modules. [Abonnements](../back/src/main/java/com/openclassrooms/mddapi/topics/FollowedTopics.java) · [Résumés](../back/src/main/java/com/openclassrooms/mddapi/publishing/PublishedArticles.java) |
| Inversion des dépendances | Le constructeur du fil reçoit ses deux contrats de lecture. Le test de dernière page fournit deux implémentations en mémoire et vérifie la pagination sans base de données. [Service](../back/src/main/java/com/openclassrooms/mddapi/feed/internal/ArticleFeed.java) · [Test de pagination](../back/src/test/java/com/openclassrooms/mddapi/feed/internal/ArticleFeedTests.java) |

Depuis `back/`, exécuter `mise exec -- sh mvnw -B -Dtest=ModuleArchitectureTests,ArticleFeedTests test`. Spring Modulith vérifie les frontières des modules et l’absence de cycles. ArchUnit interdit les dépendances directes des contrôleurs aux repositories, à JDBC et à JPA. Il contrôle aussi que les services annotés `@Service` ne dépendent ni des API HTTP et Servlet, ni de JDBC et JPA. En revue de code, vérifier que les nouvelles règles sont placées dans le service qui en porte la responsabilité et que chaque implémentation respecte le contrat consommé. [Tests d’architecture](../back/src/test/java/com/openclassrooms/mddapi/architecture/ModuleArchitectureTests.java)
