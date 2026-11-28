# ADR-0004 · Conserver la session du navigateur côté serveur

| Statut | Date de consignation | Exigences concernées |
| --- | --- | --- |
| Appliquée au MVP | 2026-11-28 | SEC-001, SEC-002 |

## Contexte et options

Le navigateur est le seul client du MVP. Un membre doit pouvoir se déconnecter et un changement de mot de passe doit révoquer ses sessions ouvertes. Des JWT avec renouvellement demanderaient de gérer la rotation des jetons et leur révocation avant expiration. Un fournisseur d’identité externe deviendrait pertinent si ORION demandait une authentification unique.

## Décision et conséquences

Spring Session JDBC conserve les sessions dans MySQL. Le navigateur présente le cookie opaque `SESSION` (`HttpOnly`, `Secure`, `SameSite=Lax`). Angular récupère le jeton CSRF par `GET /api/csrf` et le transmet dans `X-CSRF-TOKEN` pour les écritures. La connexion renouvelle l’identifiant de session et le jeton. Le serveur peut révoquer l’accès dès la requête suivante, ce qui rend les requêtes authentifiées dépendantes de MySQL. [Configuration de sécurité](../back/src/main/java/com/openclassrooms/mddapi/identity/internal/SessionSecurity.java) · [Client CSRF](../front/src/app/session/csrf.api.ts)

La recette applique une expiration après 24 heures d’inactivité ou sept jours depuis la connexion, à la première échéance. La confirmation de ces durées par le responsable produit reste ouverte. [Durée d’inactivité](../back/src/main/resources/application.properties) · [Durée maximale et révocation](../back/src/main/java/com/openclassrooms/mddapi/identity/internal/SessionLifetime.java)

## Vérification

Les tests HTTP vérifient la rotation du cookie et du jeton, puis le refus de la session après déconnexion. Le test de changement de mot de passe ouvre deux sessions pour le titulaire et une pour un autre compte. Seul ce dernier garde accès à son profil. [Tests de session](../back/src/test/java/com/openclassrooms/mddapi/api/SessionApiTests.java) · [Tests du profil](../back/src/test/java/com/openclassrooms/mddapi/api/ProfileApiTests.java)
