# ADR-0002 · Partager l’état de session et garder le tri et la pagination dans le fil

| Statut | Date de consignation | Exigences concernées |
| --- | --- | --- |
| Appliquée au MVP | 2026-11-28 | TECH-001, FIL-001 |

## Contexte et options

Après une réouverture du navigateur, l’accueil et la navigation doivent savoir si la session est encore valable. L’ordre du fil et sa page courante ne concernent que l’écran Articles. Un store global pour tous les écrans obligerait à y synchroniser ces valeurs à chaque navigation.

## Décision et conséquences

Les pages Angular sont organisées par fonctionnalité. Un SignalStore NgRx partagé porte le statut de session et les actions de connexion et de déconnexion. Quand le statut est inconnu, la garde de l’accueil consulte `GET /api/me`. Le fil conserve son ordre et ses résultats dans le composant et passe par `FeedApi` pour charger une page. Revenir sur le fil recrée son état initial. Si le produit demande de conserver le tri entre deux visites, il faudra décider où le mémoriser. [Store de session](../front/src/app/session/session.store.ts) · [Composant du fil](../front/src/app/pages/feed/feed.component.ts)

## Vérification

Dans le job `Frontend verification`, les tests de la garde simulent une réponse de profil et une réponse `401`. Ils vérifient respectivement la redirection vers le fil et l’accès à la connexion. Les tests du fil exercent le changement d’ordre. [Tests de la garde](../front/src/app/session/returning-session.guard.spec.ts) · [Tests du fil](../front/src/app/pages/feed/feed.component.spec.ts)
