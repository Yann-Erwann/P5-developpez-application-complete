# ADR-0008 · Exiger les parcours navigateur du MVP avant fusion

| Statut | Date de consignation | Exigences concernées |
| --- | --- | --- |
| Appliquée au MVP | 2026-11-28 | QUAL-002, ENV-002 |

## Contexte et options

Les tests Java et Angular peuvent réussir séparément alors que le navigateur ne parvient plus à inscrire un membre via le frontal HTTPS. Le premier contrôle du 28 novembre exécutait l’inscription et la connexion avec Playwright sur une pile Compose isolée. La mission recommande Cypress pour les tests du navigateur. Les parcours du profil, du catalogue, du fil et des contributions doivent également réussir sur la pile livrée.

Conserver les filtres de chemins au déclenchement laisserait le statut obligatoire en attente sur une PR documentaire. Un job conditionnel permettrait d’économiser un déploiement sur ces PR, au prix d’une règle supplémentaire pour identifier toutes les modifications susceptibles d’affecter le parcours. [Comportement des contrôles requis sur GitHub](https://docs.github.com/en/pull-requests/how-tos/merge-and-close-pull-requests/troubleshooting-required-status-checks)

## Décision et conséquences

Chaque PR exécute les neuf scénarios Cypress en Chrome sur ordinateur et mobile, soit 18 essais. Le job `Deployment verification` reste obligatoire sur une révision à jour de `main`, avec les deux contrôles de compilation, de tests et de couverture. Une modification documentaire déclenche la même suite. Les rapports JaCoCo et Jest appliquent le seuil de 70 % de lignes dans chaque couche. [Workflow de déploiement](../.github/workflows/deployment.yml) · [Règle de qualité](../.github/rulesets/main-quality.json)

Le 30 novembre 2026, le premier essai Cypress a permis de comparer l’inscription et la connexion aux résultats Playwright sur les deux formats. Après le portage des huit autres scénarios, Cypress prend en charge toute la recette. Le workflow prépare deux thèmes et trois articles sur une base neuve. Chaque scénario crée les comptes dont il a besoin. Les captures des deux formats sont conservées 14 jours dans l’artefact `browser-screenshots`. [Scénarios et commande locale](../README.md#rejouer-les-parcours-cypress)

## Vérification

En recette locale le 30 novembre 2026, les 18 essais Playwright de référence puis les 18 essais Cypress ont réussi sur des piles Compose isolées. Chrome for Testing 156 a exécuté les six fichiers Cypress en 48 secondes, sans essai ignoré. Cypress a redimensionné la fenêtre du navigateur de bureau pour vérifier le rendu responsive et a produit 15 captures en 1 440 × 900 et 16 en 390 × 844.

Sur la règle initiale, GitHub a bloqué une PR dont l’inscription renvoyait 503. Le même contrôle a réussi sur une PR documentaire. Pour vérifier le périmètre étendu après publication, ouvrir le job de la révision concernée, contrôler les 18 résultats Cypress et ouvrir les captures de l’artefact. [PR témoin](https://github.com/Yann-Erwann/P5-developpez-application-complete/pull/16) · [PR documentaire](https://github.com/Yann-Erwann/P5-developpez-application-complete/pull/17)
