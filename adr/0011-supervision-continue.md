# ADR-0011 · Superviser MDD depuis un hôte indépendant

| Statut | Date | Exigence |
| --- | --- | --- |
| Disponible pour le déploiement | 2026-11-29 | OPS-001 |

## Contexte et décision

Le MVP interne doit rester observable pendant l’usage réel et lorsqu’une panne arrête la VM applicative. Le banc k6 conserve des mesures liées à un passage et regroupe ses outils sur le poste de test. ORION ne dispose actuellement ni d’un service de supervision distinct ni d’un canal d’alerte désigné. L’équipe peut installer la pile fournie sur une seconde VM Linux et l’alimenter depuis la VM MDD sur le réseau privé. Une offre managée deviendrait une option si ORION en disposait.

L’agent Alloy collecte les métriques Spring, Caddy, hôte et MySQL et expédie les journaux des conteneurs. Telegraf collecte les statistiques Docker par une passerelle de lecture locale. Le serveur indépendant conserve les métriques dans Prometheus et les journaux dans Loki. Grafana fournit le tableau de bord authentifié. Alertmanager regroupe les alertes et transmet les ouvertures et résolutions à un webhook lorsqu’il est configuré. Le choix implique de maintenir et sauvegarder un second hôte.

Deux sondes externes observent l’accueil et la réponse de l’API à un visiteur. Une troisième, activée avec un compte synthétique, vérifie la connexion, la lecture du fil et la déconnexion. Le bénéficiaire d’alerte valide les seuils sur les pointes d’usage réelles et la réception lors d’une panne. [Installation et recette](../docker/monitoring/README.md)

## Vérifications du 29 novembre 2026

Deux projets Compose isolés sur le même moteur ont simulé les hôtes applicatif et de supervision. Les cinq cibles ont fourni des mesures et Loki a reçu les journaux des trois services. Grafana a refusé la consultation anonyme et affiché ses 21 panneaux après authentification. La sonde du compte fictif a confirmé une lecture du fil. Lors de l’arrêt de la base de recette, l’accueil est resté accessible et le récepteur webhook de test a reçu les alertes API, MySQL et lecture du fil. Les tests automatisés de règles couvrent aussi une collecte absente et le rétablissement d’une sonde. [Règles et tests](../docker/monitoring/server/rules-test.yml)

L’arrêt du seul agent Alloy a déclenché une alerte de rupture de collecte après environ trois minutes. Après le redémarrage, les cinq cibles ont repris leur émission et le webhook a reçu les résolutions des quatre alertes. Le contrôle des 45 lignes Loki du parcours authentifié a recherché sept valeurs témoins de mot de passe, de cookie et de jeton CSRF. Aucune n’y figurait.

La recette sur deux machines indépendantes et la confirmation d’une notification par l’équipe d’ORION restent à effectuer sur le déploiement cible.
