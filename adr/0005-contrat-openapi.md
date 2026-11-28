# ADR-0005 · Versionner le contrat HTTP et le vérifier côté client et serveur

| Statut | Date de consignation | Exigences concernées |
| --- | --- | --- |
| Appliquée au MVP | 2026-11-28 | API-001 |

## Contexte et options

La connexion Angular appelle `POST /api/session`. Dans Spring, un filtre traite cette opération avant les contrôleurs MVC. Un contrat généré à partir des seuls contrôleurs manquerait donc la connexion. Une collection de requêtes permet de rejouer un parcours choisi, mais une revue manuelle peut laisser passer un renommage de champ ou une perte de nullabilité. [Filtre de connexion](../back/src/main/java/com/openclassrooms/mddapi/identity/internal/JsonLoginFilter.java)

## Décision et conséquences

Le fichier `back/openapi.yaml` décrit les opérations publiques et protégées. Sur chaque PR, oasdiff vérifie sa validité et le compare à la révision cible. Les tests HTTP Spring confrontent les réponses réelles au contrat. Côté Angular, TypeScript compare les types des services aux déclarations générées depuis le même document. Faire évoluer une opération demande donc de vérifier le contrat, le serveur et ses consommateurs dans la même revue. [Contrat OpenAPI](../back/openapi.yaml) · [Contrôle des réponses Spring](../back/src/test/java/com/openclassrooms/mddapi/api/SessionHttpFixture.java) · [Assertions Angular](../front/tests/angular-http.contract.ts)

## Vérification

Dans la CI, `Backend verification` valide le document, détecte les ruptures sur les PR et exécute les tests HTTP. `Frontend verification` compile les assertions de types. Par exemple, `nextCommentCursor` peut valoir `null` sur la dernière page d’une discussion. Un client exigeant un nombre échoue à la compilation. Les scénarios HTTP et navigateur restent nécessaires pour vérifier les droits et l’enchaînement des écrans. [Workflow CI](../.github/workflows/ci.yml) · [Commandes de reproduction](../README.md#vérifier-le-projet)
