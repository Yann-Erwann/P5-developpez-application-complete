# ADR-0009 · Retirer l’API du trafic pendant une panne MySQL

| Statut | Date de consignation | Exigences concernées |
| --- | --- | --- |
| Appliquée au MVP | 2026-11-28 | OPS-001, ENV-002, SEC-002 |

## Contexte et options

L’ancienne sonde attendait un refus de connexion anonyme sur le profil. Ce refus pouvait être renvoyé pendant une panne SQL. Redémarrer Spring à chaque panne MySQL interromprait aussi le processus chargé de reprendre les connexions. Le fil, les comptes et les sessions dépendent tous de MySQL.

## Décision et conséquences

Spring Boot Actuator fournit deux sondes sur le même port que l’API. La sonde de vie suit l’état du processus. La sonde de disponibilité associe l’état de Spring et la connexion au pool JDBC. Docker vérifie la disponibilité au démarrage. Pendant l’exécution, Caddy interroge la disponibilité toutes les cinq secondes et suspend le routage de `/api` dès un échec. Il reprend après un succès. Angular continue de servir les fichiers statiques pendant la panne. [Configuration Spring](../back/src/main/resources/application.properties) · [Compose](../docker/compose.yaml) · [Frontal](../docker/Caddyfile)

Les sondes acceptent des lectures HTTP internes et renvoient uniquement le statut. Une chaîne de sécurité sans session les isole du mécanisme d’authentification JDBC. Caddy réserve l’espace de chemins `/actuator` au réseau interne. Le pool accorde deux secondes pour obtenir une connexion et Caddy quatre secondes pour recevoir la réponse de sa sonde. Le retrait et la reprise du trafic prennent donc un délai de détection. Lors d’un démarrage initial, Compose attend que MySQL réponde avant de lancer Spring et ses migrations. [Sécurité des sondes](../back/src/main/java/com/openclassrooms/mddapi/identity/internal/SessionSecurity.java) · [Sondes Actuator](https://docs.spring.io/spring-boot/3.5/reference/actuator/endpoints.html#actuator.endpoints.kubernetes-probes) · [Contrôles actifs Caddy](https://caddyserver.com/docs/caddyfile/directives/reverse_proxy#active-health-checks)

## Vérification

Le contrôle de déploiement arrête uniquement le MySQL de recette. Il vérifie la vie à 200, la disponibilité à 503, le retrait de la route métier et la page Angular à 200. Au retour de MySQL, la même instance Java redevient disponible puis Cypress vérifie notamment la création d’un compte et l’ouverture de son fil par le frontal HTTPS. Le contrôle cherche également les valeurs témoins du cookie de session et du jeton CSRF dans les journaux de l’API et du frontal. [Recette automatisée](../.github/workflows/deployment.yml) · [Tests des accès et du contenu des sondes](../back/src/test/java/com/openclassrooms/mddapi/api/HealthProbeTests.java)
