# Décisions d’architecture de MDD

Ces fiches expliquent les choix qui engagent plusieurs parties de l’application. Chaque fiche relie un besoin du MVP à une décision, à ses conséquences et à un moyen de vérifier qu’elle est toujours respectée.

| ADR | Décision | Statut |
| --- | --- | --- |
| [0001](0001-monolithe-modulaire.md) | Organiser l’API Spring par métier dans un monolithe | Appliquée au MVP |
| [0002](0002-etat-angular.md) | Partager l’état de session et garder le tri et la pagination dans le fil | Appliquée au MVP |
| [0003](0003-mysql-migrations.md) | Versionner le schéma MySQL et isoler la base de test | Appliquée au MVP |
| [0004](0004-session-serveur.md) | Conserver la session du navigateur côté serveur | Appliquée au MVP |
| [0005](0005-contrat-openapi.md) | Versionner le contrat HTTP et le vérifier côté client et serveur | Appliquée au MVP |
| [0006](0006-deploiement-compose.md) | Déployer la démonstration complète avec Compose | Appliquée au MVP |
| [0007](0007-maintenance-dependances.md) | Migrer Angular vers une version maintenue et corriger les dépendances de Spring Boot 3 | Appliquée au MVP |
| [0008](0008-controles-de-fusion.md) | Exiger le parcours d’inscription et de connexion avant fusion | Appliquée au MVP |
| [0009](0009-sondes-de-sante.md) | Retirer l’API du trafic pendant une panne MySQL | Appliquée au MVP |
| [0010](0010-observation-banc-fil.md) | Observer le banc du fil avec Prometheus et Grafana | Appliquée au banc |
| [0011](0011-supervision-continue.md) | Superviser MDD depuis un hôte indépendant | Disponible pour le déploiement |

## Faire évoluer le registre

Pour un nouveau choix structurant, copier le [modèle](modele.md) sous le prochain numéro libre, lui donner un titre qui énonce le choix et ajouter une ligne au tableau. Une fiche peut être *Proposée* pendant la discussion. Le statut *Appliquée au MVP* indique que le dépôt permet de vérifier le choix. Les validations produit encore attendues figurent dans la fiche concernée.

Lorsqu’une décision change, créer la fiche qui explique le nouvel arbitrage. Passer l’ancienne au statut *Remplacée*, relier les deux fiches et actualiser le tableau. Une précision ou un lien de preuve peut être corrigé dans la fiche existante.
