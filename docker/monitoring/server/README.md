# Héberger la supervision de MDD

Cette pile s’exécute sur un hôte Linux distinct de la VM MDD. Elle conserve 15 jours de métriques dans Prometheus et sept jours de journaux dans Loki. Grafana affiche le tableau de bord MDD et Alertmanager reçoit les alertes. La VM de supervision doit pouvoir résoudre et joindre le domaine HTTPS de l’application par le même chemin réseau qu’un utilisateur.

## Préparer l’hôte

Depuis un clone de MDD sur la VM de supervision, réserver un nom DNS privé et une adresse sur le réseau d’ORION. N’autoriser que la VM MDD à joindre le port d’ingestion. L’exemple utilise `supervision.orion.example` et `10.20.0.12` à remplacer. Réserver suffisamment de disque pour les deux durées de rétention et y conserver les volumes Docker entre les déploiements.

```bash
set -eu -o pipefail
umask 077
state="${XDG_CONFIG_HOME:-$HOME/.config}/mdd-monitoring"
mkdir -p "$state/secrets"
chmod 700 "$state" "$state/secrets"
server_dir="$(git rev-parse --show-toplevel)/docker/monitoring/server"
cp -n "$server_dir/probe-targets.example.yml" "$state/probes.yml"
```

Dans `$state/probes.yml`, remplacer les deux URL d’exemple par l’accueil HTTPS de MDD et son chemin `/api/me`. Ce fichier accepte des URL sans identifiants. Les deux sondes attendent respectivement la page Angular et le problème JSON HTTP 401 renvoyé à un visiteur anonyme. La seconde passe par Caddy qui vérifie la disponibilité de Spring et de sa base. La sonde de lecture du fil utilise en complément le groupe facultatif `mdd_feed` lorsque le compte de test est disponible.

À la première installation, générer deux mots de passe distincts. Le frontal conserve uniquement l’empreinte du secret d’ingestion. Les processus Grafana et Prometheus s’exécutent avec leurs propres identifiants Unix et doivent pouvoir lire leurs fichiers montés. Le répertoire parent en mode 700 sur l’hôte protège les secrets.

```bash
test -s "$state/secrets/grafana-password" || openssl rand -hex -out "$state/secrets/grafana-password" 32
test -s "$state/secrets/ingest-password" || openssl rand -hex -out "$state/secrets/ingest-password" 32
if ! test -s "$state/secrets/ingest-users.caddy"; then
  caddy_image=caddy:2.11.9-alpine@sha256:003a97808e781aa9f7e75cc2f43d34d461099031faf5e20faefb9f61126836f0
  hash=$(docker run --rm -i "$caddy_image" caddy hash-password < "$state/secrets/ingest-password")
  printf 'alloy %s\n' "$hash" > "$state/secrets/ingest-users.caddy"
fi
chmod 444 "$state/secrets/grafana-password" "$state/secrets/ingest-users.caddy"
chmod 644 "$state/probes.yml"
```

Créer `$state/server.env` avec les chemins absolus correspondant à l’hôte. Donner à `MDD_MONITOR_PROBE_CA` le bundle des autorités acceptées pour le site MDD si l’entreprise utilise une autorité interne. Par défaut, Blackbox utilise le bundle système Linux de la VM de supervision, monté en lecture seule.

```dotenv
MDD_MONITOR_SERVER_SECRETS_DIR=/chemin/prive/mdd-monitoring/secrets
MDD_MONITOR_PROBE_TARGETS=/chemin/prive/mdd-monitoring/probes.yml
MDD_MONITOR_INGEST_HOST=supervision.orion.example
MDD_MONITOR_BIND_IP=10.20.0.12
MDD_MONITOR_INGEST_PORT=9443
MDD_MONITOR_GRAFANA_PORT=3000
MDD_MONITOR_ALERT_PORT=9093
```

## Démarrer et raccorder la collecte

```bash
monitor() { docker compose --env-file "$state/server.env" -f "$server_dir/compose.yaml" "$@"; }
monitor config -q
monitor up -d
monitor exec -T prometheus promtool check config /etc/prometheus/prometheus.yml
monitor exec -T alertmanager amtool check-config /etc/alertmanager/active.yml
monitor exec -T ingress cat /data/caddy/pki/authorities/local/root.crt > "$state/ingest-ca.crt"
```

Pour vérifier les déclenchements et les rétablissements des règles hors ligne avec la même version de Prometheus, utiliser le test fourni.

```bash
prom_image=prom/prometheus:v3.16.0@sha256:e04987641b57704f408e31f6373ba4138ecf27cb4a165d24aabb6c38fddd0f06
docker run --rm --network none --entrypoint /bin/promtool \
  -v "$server_dir:/verification:ro" -w /verification "$prom_image" test rules rules-test.yml
```

Transmettre de façon privée à la VM MDD `ingest-password` et le certificat public `ingest-ca.crt`, puis contrôler l’empreinte du certificat par un canal de confiance. L’utilisateur d’ingestion est `alloy`. Les seules routes publiées par le frontal sont `POST /api/v1/write` et `POST /loki/api/v1/push`. Les URLs de destination de l’agent utilisent `https://supervision.orion.example:9443`. Sauvegarder le volume `ingress-data` qui conserve l’autorité interne. Sa recréation impose de mettre à jour la confiance côté MDD.

Depuis un poste d’exploitation, ouvrir un tunnel SSH avec les ports choisis puis visiter Grafana sur `http://127.0.0.1:3000`. L’utilisateur initial est `admin`, le mot de passe initial est celui du fichier `grafana-password`. Grafana authentifie les consultations et conserve les comptes dans son volume. L’interface des alertes actives et des silences se trouve sur `http://127.0.0.1:9093` à travers le même tunnel. Restreindre l’accès SSH aux opérateurs autorisés.

```bash
ssh -N -L 3000:127.0.0.1:3000 -L 9093:127.0.0.1:9093 operateur@supervision.orion.example
```

## Notifier une personne

Par défaut les alertes actives sont visibles dans Alertmanager. Pour envoyer les ouvertures et les rétablissements, provisionner un récepteur qui accepte le format JSON webhook d’Alertmanager. Stocker son URL HTTPS dans `$state/secrets/alert-webhook`, en mode 444 sous le répertoire privé, puis activer la surcharge. Utiliser cette même paire de fichiers pour les redéploiements. Les chaînes de requête incluses dans l’URL restent dans le fichier secret.

```bash
notify() {
  docker compose --env-file "$state/server.env" -f "$server_dir/compose.yaml" \
    -f "$server_dir/compose.notify.yaml" "$@"
}
notify config -q
notify up -d alertmanager
notify exec -T alertmanager amtool check-config /etc/alertmanager/active.yml
```

En préproduction, garder l’URL de référence et ajouter au fichier de cibles une seconde adresse de test temporaire avec le module `mdd_web`, qui renvoie HTTP 503. Vérifier en moins de quelques minutes l’état `firing` puis la réception de `MddWebIndisponible` sur le canal choisi. Rétablir la réponse HTTP 200 contenant la page Angular et vérifier la notification de résolution avant de retirer la cible. Lors du remplacement d’un fichier monté avec un nouvel inode, recréer le service concerné pour reprendre le montage. Pour le test d’indisponibilité de la VM, laisser la VM de supervision allumée pendant tout le scénario.

Les seuils et fenêtres sont dans [alerts.yml](alerts.yml). Ils couvrent les deux parcours HTTPS, les interruptions de collecte, MySQL, le disque, les erreurs de l’API et la saturation du pool de connexions. L’activation du parcours authentifié ajoute le contrôle d’ancienneté de sa dernière lecture réussie. Contrôler périodiquement la réception d’une notification après tout changement de canal ou de réseau.
