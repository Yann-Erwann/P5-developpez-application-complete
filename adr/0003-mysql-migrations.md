# ADR-0003 · Versionner le schéma MySQL et isoler la base de test

| Statut | Date de consignation | Exigences concernées |
| --- | --- | --- |
| Appliquée au MVP | 2026-11-28 | ENV-001, THEME-001 |

## Contexte et options

Deux abonnements simultanés du même membre au même thème doivent laisser une seule ligne. La clé primaire composée porte cette règle dans MySQL. Une base en mémoire rendrait les tests plus légers, mais ne vérifierait ni le comportement concurrent d’InnoDB ni la compatibilité des migrations avec MySQL. Réutiliser la base de démonstration rendrait les tests dépendants des données présentes. [Migration des abonnements](../back/src/main/resources/db/migration/V3__topics.sql)

## Décision et conséquences

Flyway applique les migrations SQL versionnées, y compris celles des sessions JDBC. Hibernate valide les tables qu’il connaît. Pour la démonstration, Compose conserve MySQL dans un volume nommé. Les tests d’intégration démarrent par défaut un MySQL éphémère avec Testcontainers. Ils peuvent ainsi tester une migration ou des écritures concurrentes sans toucher aux comptes de démonstration. La suite nécessite un moteur Docker et paie le temps de démarrage du serveur. [Migrations](../back/src/main/resources/db/migration) · [Configuration Spring](../back/src/main/resources/application.properties) · [Service MySQL](../docker/compose.yaml) · [Profil de test](../back/src/test/resources/application-test.properties)

## Vérification

Avec Docker disponible, exécuter `mise exec -- sh mvnw -B -Dtest=TopicCatalogApiTests test` depuis `back/`. Le scénario d’abonnement envoie deux requêtes concurrentes et vérifie les deux réponses `204`, puis la présence du thème une seule fois dans le catalogue suivi. Lors d’un changement de version MySQL, rejouer aussi les migrations sur une copie de base peuplée. [Tests du catalogue](../back/src/test/java/com/openclassrooms/mddapi/api/TopicCatalogApiTests.java)
