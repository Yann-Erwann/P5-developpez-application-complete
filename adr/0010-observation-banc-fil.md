# ADR-0010 · Observer le banc du fil avec Prometheus et Grafana

| Statut | Date de consignation | Exigences concernées |
| --- | --- | --- |
| Appliquée au banc | 2026-11-29 | PERF-001, PERF-002, SEC-002 |

## Contexte et options

Le rapport k6 compare des révisions sur tout un passage. Les courbes aident à situer un pic et à rapprocher ce que mesurent le client de charge, Spring, le pool SQL et un navigateur. Recalculer le p95 global à partir des p95 de la courbe ferait perdre la distribution réelle. Une pile incorporée à chaque passage faciliterait le raccordement réseau, mais son arrêt interromprait la comparaison avec les passages précédents.

## Décision et conséquences

Une pile Compose dédiée conserve les séries dans un volume Prometheus. Le test k6 envoie ses histogrammes et les valeurs finales du même objet que `metrics.json` via OpenTelemetry. Grafana filtre les mesures par identifiant de passage. Les courbes p95 calculent un quantile par fenêtre de vingt secondes à partir des histogrammes. Le résumé affiche le p95 du rapport pour le passage complet.

Une surcharge Compose optionnelle raccorde Spring au réseau interne de collecte et associe le label `testid` à ses séries. Prometheus utilise un seul alias réseau pour le banc. Exécuter un seul banc observé à la fois. Au pas de cinq secondes, une contention plus brève peut ne pas être visible dans les jauges Hikari. Les valeurs Spring incluent les appels API du navigateur et de l’échauffement.

La préparation lit la variable globale `max_connections` via sa connexion MySQL existante. k6 transmet cette valeur par passage et Grafana l’affiche à côté de la capacité du pool Hikari. Cet instantané situe les deux plafonds sans interroger la base pendant la charge.

La collecte de diagnostic du banc lit `/proc/stat` et les compteurs cgroups v2 du poste qui exécute Docker et k6. Elle lit les deux digests du fil dans Performance Schema. Ce choix réutilise le récepteur OpenTelemetry et les commandes du banc. Des exporteurs séparés comme Node Exporter, cAdvisor et mysqld_exporter restent une option pour une préproduction distante. Les séries de diagnostic portent l’environnement, l’instance et le projet Compose. L’association avec le passage repose sur un seul banc à la fois et la plage horaire sélectionnée. La lecture SQL toutes les cinq secondes et le collecteur font partie du coût du passage.

Le scénario publie la consigne de chaque palier, les repères temporels et les mesures de la fenêtre stable. Le rapport conserve à la fois la durée utilisée pour calculer le débit moyen et le temps observé entre la première phase et la dernière lecture terminée. Le tableau ne qualifie un palier que lorsque les objectifs sont renseignés. Même quand ils sont tenus, un autre passage est nécessaire avant de retenir un débit soutenable.

Le bilan stable affiche les itérations prévues, démarrées et valides ainsi que le p95 mesuré sur les lectures valides de cette fenêtre. Pour diagnostiquer une consigne manquée, les panneaux voisins reprennent les VU actifs et libres, le compteur natif des itérations non lancées et la moyenne des itérations complètes pour chaque palier. Les deux dernières valeurs couvrent le scénario entier. Elles distinguent la saturation des VU des erreurs sur les lectures effectivement lancées. Le profil affiche la préallocation, le plafond et le pic de VU actifs observé.

Prometheus interroge `GET /actuator/prometheus` sur le port interne de Spring. Avec l’option activée, ce GET anonyme renvoie HTTP 200 et une exposition Prometheus contenant méthodes, routes, statuts, histogrammes et compteurs du pool. La chaîne Spring refuse les écritures avec HTTP 403. Caddy répond HTTP 404 sur cet espace de chemins. La configuration normale garde l’endpoint désactivé. [Sécurité Spring](../back/src/main/java/com/openclassrooms/mddapi/identity/internal/SessionSecurity.java) · [Surcharge du banc](../back/src/test/k6/compose.observability.yaml) · [Collecte Prometheus](../back/src/test/k6/observability/prometheus.yml)

La sonde facultative k6/browser pilote Chromium sur les titres de la fixture. La page horodate le clic et la première frame affichant le titre attendu. Un processus k6 indépendant conserve les 20 utilisateurs du générateur et publie uniquement la jauge historique du navigateur avec le passage et l’ordre de tri. Chromium ajoute du travail sur le poste. Utiliser le même mode de collecte et le même profil navigateur pour comparer des révisions. [Protocole du banc](../back/src/test/k6/README.md)

## Vérification

Exécuter le banc et vérifier que la révision et les six valeurs de synthèse correspondent au JSON. Examiner les deux séries k6 par tri, le p95 Spring, le volume de `GET /api/feed` et les séries Hikari. Si le parcours navigateur est activé, vérifier les points du navigateur pour les deux sens de tri dans Prometheus sur la même période. Tester le GET interne et les refus de POST et d’accès par Caddy. Après arrêt du banc, rouvrir l’identifiant conservé dans Grafana.

Le 30 novembre 2026, le passage `k6-browser-20261130T194936Z-sy0ub5cf` sous k6 2.4.0 et Chrome 156 a produit sept points dans chaque sens, consultés dans Prometheus après l’arrêt du banc. Les 14 horodatages se situent dans la minute de charge à 20 utilisateurs. Le générateur a validé 11 051 lectures sur 10 000 articles, avec zéro erreur HTTP, de transport ou de contenu.

Pour le diagnostic, lancer deux paliers avec le collecteur. Comparer les phases et les durées au rapport, vérifier les digests et leurs plans. Pour un essai isolé avec quota CPU, vérifier le quota et les périodes bridées dans Prometheus. Vérifier les repères et les deux lignes de bilan ainsi que la concordance des VU, des départs manqués et des durées moyennes avec le rapport. [Collecte du diagnostic](../back/src/test/k6/README.md#collecter-le-cpu-et-les-requêtes-sql-du-banc)
