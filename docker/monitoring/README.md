# Superviser MDD en continu

Le tableau de bord **MDD · Production** rapproche l’état vu par un salarié des métriques de Caddy, Spring, MySQL, Docker et de la VM Linux. Alloy transmet les métriques toutes les 15 secondes et les journaux des trois services à un second hôte. Celui-ci conserve l’historique et continue à sonder MDD quand la VM applicative est arrêtée.

## Installer le serveur hors de la VM MDD

Prévoir une seconde machine Linux avec Docker Compose, un disque persistant, une adresse privée et un chemin HTTPS jusqu’au domaine MDD. Suivre le [guide serveur](server/README.md) pour démarrer Prometheus, Loki, Grafana, les sondes et Alertmanager. Récupérer le certificat public de l’autorité d’ingestion et le secret d’écriture pour l’agent. Les accès Grafana et Alertmanager passent par un tunnel SSH. Le canal de notification peut être raccordé une fois son destinataire connu.

Avant de renseigner les cibles, ouvrir l’accueil depuis cette seconde machine avec le DNS et le certificat prévus pour les salariés. La démonstration Compose publie uniquement sur la boucle locale de la VM MDD. Une URL `localhost` fournie à une sonde distante désignerait la machine de supervision.

## Installer l’agent sur la VM applicative

Depuis le clone correspondant au déploiement, reprendre le nom Compose et le fichier d’environnement de l’instance en service. Les commandes supposent un moteur Docker Linux avec le socket local habituel. Les chemins et le DNS du réseau privé ci-dessous sont des exemples.

```bash
set -eu -o pipefail
umask 077
repo=$(git rev-parse --show-toplevel)
app_project=mdd
app_env="${MDD_MYSQL_SECRETS_DIR:-$HOME/.config/mdd/mysql}/compose.env"
agent_state="${XDG_CONFIG_HOME:-$HOME/.config}/mdd-supervision-agent"
mkdir -p "$agent_state"
chmod 700 "$agent_state"
app() { docker compose -p "$app_project" --env-file "$app_env" -f "$repo/docker/compose.yaml" "$@"; }
```

Déposer `ingest-password` et `ingest-ca.crt` dans `$agent_state`. Le compte MySQL dédié lit les compteurs globaux. Pour une première installation, générer un secret et créer le compte dans la base existante. Conserver le même fichier lors des redéploiements. Si l’administrateur MySQL a déjà créé ce compte, utiliser son secret et vérifier ses droits.

```bash
test -s "$agent_state/mysql-password" || openssl rand -hex -out "$agent_state/mysql-password" 32
dbpw=$(cat "$agent_state/mysql-password")
[[ "$dbpw" =~ ^[a-f0-9]{64}$ ]]
printf "CREATE USER IF NOT EXISTS 'mdd_monitor'@'%%' IDENTIFIED BY '%s' REQUIRE SSL WITH MAX_USER_CONNECTIONS 3;\nSHOW GRANTS FOR 'mdd_monitor'@'%%';\n" "$dbpw" |
  app exec -T mysql sh -ec 'MYSQL_PWD="$(cat /run/secrets/mysql_root_password)" exec mysql --user=root'
printf 'mdd_monitor:%s@tcp(mysql:3306)/?tls=true' "$dbpw" > "$agent_state/mysql-dsn"
unset dbpw
chmod 444 "$agent_state/mysql-dsn" "$agent_state/ingest-password" "$agent_state/ingest-ca.crt"
```

Sur la VM, le compte dispose de `USAGE` et utilise TLS. Pour `tls=true`, le certificat MySQL doit être valable pour le nom employé dans le DSN et son autorité figurer dans le bundle confié à Alloy. Le mode `tls=skip-verify` utilisé pour la recette sur une base jetable chiffre la connexion sans authentifier le serveur. Les fichiers montés en lecture seule restent protégés sur l’hôte par le répertoire privé.

Créer `$agent_state/agent.env` avec les chemins absolus. Utiliser un identifiant de VM stable et remplacer le numéro de groupe par la sortie de `stat -c %g /var/run/docker.sock`. Le répertoire vide utilisé pour mesurer l’espace disponible doit être sur le système de fichiers racine de la VM.

```dotenv
MDD_MONITOR_INSTANCE=mdd-prod-01
MDD_METRICS_WRITE_URL=https://supervision.orion.example:9443/api/v1/write
MDD_LOKI_WRITE_URL=https://supervision.orion.example:9443/loki/api/v1/push
MDD_MONITOR_WRITE_PASSWORD_FILE=/chemin/prive/mdd-supervision-agent/ingest-password
MDD_MONITOR_CA_FILE=/chemin/prive/mdd-supervision-agent/ingest-ca.crt
MDD_MONITOR_MYSQL_DSN_FILE=/chemin/prive/mdd-supervision-agent/mysql-dsn
MDD_MONITOR_MYSQL_CA_FILE=/chemin/prive/mdd-supervision-agent/mysql-ca.pem
MDD_DOCKER_GID=123
```

Fournir le certificat public de l’autorité MySQL dans `mysql-ca.pem`. Si celle-ci est déjà dans le bundle de la VM, omettre `MDD_MONITOR_MYSQL_CA_FILE` pour utiliser ce bundle. Deux répertoires vides fournissent les mesures d’espace libre. `MDD_ROOTFS_PROBE_DIR` est par défaut `/.mdd-rootfs-probe` et `MDD_MYSQL_FS_PROBE_DIR` vaut `/var/lib/docker/.mdd-volume-fs-probe`. Si Docker ou le volume MySQL utilise un autre disque, choisir un répertoire vide sur ce disque. Vérifier avec `stat -c %d` que ce répertoire et le point de montage du volume MySQL ont le même identifiant de système de fichiers. Le collecteur lit l’espace disque sans monter les données SQL.

Le démarrage suivant reprend le projet, la base et les volumes existants. Si le déploiement utilise déjà des surcharges Compose, les conserver dans la commande avant la surcharge de supervision. Prévoir le redémarrage de l’API et du frontal lors de la première activation. Reconstruire l’image web depuis cette révision pour charger les points d’inclusion Caddy.

```bash
observed() {
  docker compose -p "$app_project" --env-file "$app_env" --env-file "$agent_state/agent.env" \
    -f "$repo/docker/compose.yaml" -f "$repo/docker/compose.monitoring.yaml" "$@"
}
observed config -q
observed build web
observed up -d api web docker-reader docker-metrics alloy
observed ps
```

Le service `docker-reader` accède au socket Docker et filtre les opérations de lecture sur un réseau privé. Ces lectures comprennent les métadonnées et les journaux des conteneurs. Réserver la VM aux charges de confiance. Les chemins de collecte Caddy et Spring restent internes. Les journaux d’accès Caddy conservent le statut et identifient la connexion, l’inscription et les demandes de jeton CSRF sans enregistrer les en-têtes ni les paramètres d’URL.

Vérifier aussi la rotation des journaux locaux de Docker. La rétention de Loki s’applique à la copie distante. Avec le pilote `json-file`, une rotation par taille sur la VM évite que le journal d’accès remplisse le disque. Appliquer la politique d’exploitation de l’hôte lors du déploiement des services.

## Vérifier la lecture authentifiée

Sur la machine de supervision, le [parcours du fil](feed/member.hurl) se connecte, vérifie le contenu de la première page et ferme sa session. Il s’exécute une fois par minute. Un échec laisse inchangé l’horodatage de dernière réussite. L’alerte signale une lecture trop ancienne, même si le frontal continue de répondre.

Créer un compte MDD dédié avec un identifiant alphanumérique et un mot de passe aléatoire compatible avec les règles du projet, par exemple `Mm1!` suivi de 32 octets hexadécimaux. Sur l’hôte de supervision, ajouter `MDD_FEED_ORIGIN=https://mdd.orion.example` au fichier `server.env`. Dans le répertoire privé des secrets du serveur, créer `feed.variables` en mode 444 avec deux lignes `identifier=…` et `password=…`. La sonde accepte un fil vide. Décommenter le groupe `mdd_feed` dans le fichier de cibles. Depuis le shell du [guide serveur](server/README.md), appliquer les fichiers sur le même projet.

```bash
docker compose --env-file "$state/server.env" -f "$server_dir/compose.yaml" \
  -f "$server_dir/../feed/compose.feed.yaml" up -d --build --wait feed-probe
monitor up -d --force-recreate prometheus
```

## Recette d’exploitation

1. Dans Grafana, ouvrir le tableau **MDD · Production**. Vérifier que les cinq cibles envoient des valeurs récentes, que les journaux des trois services sont consultables et que les sondes du site et de l’API sont au vert. Avec le compte de test, vérifier que l’âge de la dernière lecture du fil revient sous une minute.
2. En préproduction, simuler une panne de MySQL. L’accueil peut rester accessible. La base et l’API doivent passer en alerte et le fil doit cesser de confirmer ses lectures. Après la reprise, vérifier une nouvelle lecture et la résolution des alertes.
3. Une fois le [webhook Alertmanager](server/README.md#notifier-une-personne) raccordé, arrêter la VM applicative de préproduction. L’opérateur vérifie la réception de l’ouverture et de la résolution sur le canal retenu. Sauvegarder les volumes de supervision indépendamment de MDD.
