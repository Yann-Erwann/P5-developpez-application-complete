# ADR-0008 · Exiger le parcours d’inscription et de connexion avant fusion

| Statut | Date de consignation | Exigences concernées |
| --- | --- | --- |
| Appliquée au MVP | 2026-11-28 | QUAL-002, ENV-002 |

## Contexte et options

Les tests Java et Angular peuvent réussir séparément alors que le navigateur ne parvient plus à inscrire un membre via le frontal HTTPS. Le projet possède un parcours Playwright autonome sur une pile Compose isolée. Il crée ses comptes et vérifie l’inscription, le refus d’un doublon, la connexion et l’ouverture du fil.

Conserver les filtres de chemins au déclenchement laisserait le statut obligatoire en attente sur une PR documentaire. Un job conditionnel permettrait d’économiser un déploiement sur ces PR, au prix d’une règle supplémentaire pour identifier toutes les modifications susceptibles d’affecter le parcours. [Comportement des contrôles requis sur GitHub](https://docs.github.com/en/pull-requests/how-tos/merge-and-close-pull-requests/troubleshooting-required-status-checks)

## Décision et conséquences

Chaque PR exécute le même parcours sur ordinateur et mobile. GitHub exige le succès de `Deployment verification`, en plus des deux contrôles de compilation, de tests et de couverture, sur une révision à jour de `main`. Une PR documentaire consomme donc elle aussi le temps d’un build et de deux essais navigateur. Le reste de la suite Playwright utilise des données de recette supplémentaires. [Workflow](../.github/workflows/deployment.yml) · [Règle de qualité](../.github/rulesets/main-quality.json)

## Vérification

Sur une branche témoin, simuler une indisponibilité de l’inscription et vérifier que les deux essais échouent et que GitHub bloque la fusion. Fermer cette PR. Sur une PR qui modifie uniquement la documentation, vérifier que le même job exécute les deux essais et autorise la fusion une fois les autres contrôles satisfaits.
