# Sauvegarder MDD et revenir à une révision connue

Cette procédure concerne la démonstration Compose locale. Avant une mise à jour, conserver ensemble la sauvegarde logique de MySQL et le commit de l’application en service. Pour revenir à ce point, reconstruire cette révision et restaurer la base dans un nouveau projet. Les écritures postérieures à la sauvegarde restent sur la pile d’origine. Si elles doivent toutes être conservées, suspendre les écritures avant la sauvegarde et jusqu’à la validation de la nouvelle révision.

## Préparer le shell

Depuis le clone de MDD, ouvrir Bash. Ces réglages servent aussi sur une machine neuve disposant du clone et de la copie privée de la sauvegarde. Sur les postes qui l’exigent, remplacer la fonction `engine` par `engine() { sudo docker "$@"; }`. La [préparation du projet](../README.md#préparer-les-secrets) décrit le fichier `compose.env`.

```bash
set -eu -o pipefail
umask 077
engine() { docker "$@"; }
repo=$(git rev-parse --show-toplevel)
recovery_file="$repo/docker/compose.recovery.yaml"
state_dir="${XDG_STATE_HOME:-$HOME/.local/state}/mdd"
```

## Prendre une sauvegarde

Utiliser le projet, le fichier d’environnement et la révision de la pile effectivement déployée. L’exemple utilise le projet de démonstration `mdd` et suppose que `HEAD` est sa révision en service.

```bash
source_project=mdd
source_env="${MDD_MYSQL_SECRETS_DIR:-$HOME/.config/mdd/mysql}/compose.env"
deployed_revision=$(git -C "$repo" rev-parse --verify 'HEAD^{commit}')
source_stack() (
  unset MDD_MYSQL_SECRETS_DIR MDD_API_UID MDD_MYSQL_PORT MDD_HTTPS_PORT
  engine compose -p "$source_project" --env-file "$source_env" \
    -f "$repo/docker/compose.yaml" -f "$recovery_file" "$@"
)
mkdir -p "$state_dir/backups"
snapshot=$(mktemp -d "$state_dir/backups/$(date -u +%Y%m%dT%H%M%SZ).XXXXXXXX")
printf '%s\n' "$deployed_revision" > "$snapshot/revision"
source_stack run --rm --no-deps -T backup | gzip > "$snapshot/mdd.sql.gz.partial"
gzip -t "$snapshot/mdd.sql.gz.partial"
mv "$snapshot/mdd.sql.gz.partial" "$snapshot/mdd.sql.gz"
(cd "$snapshot" && sha256sum revision mdd.sql.gz > SHA256SUMS.partial && mv SHA256SUMS.partial SHA256SUMS)
printf 'Sauvegarde terminée dans %s\n' "$snapshot"
```

Le premier export conserve la structure des deux tables de session vides. Le second lit les tables métier et l’historique Flyway dans une transaction InnoDB. Planifier les migrations en dehors de ces deux lectures. L’archive contient les e-mails, les empreintes de mots de passe et les publications. Conserver le répertoire complet sur un stockage privé distinct du volume MySQL et vérifier la présence du manifeste `SHA256SUMS` avant de l’utiliser. [Options de mysqldump](https://dev.mysql.com/doc/refman/8.4/en/mysqldump.html)

## Restaurer sur un volume neuf

Sur la machine de reprise, exécuter le bloc « Préparer le shell » et affecter à `snapshot` le chemin du répertoire de sauvegarde. Le clone doit contenir le commit enregistré. Dans le shell qui a servi à la sauvegarde, `snapshot` est déjà renseigné. Le bloc vérifie les empreintes puis extrait les sources du commit enregistré. Il crée de nouveaux secrets, des ports de boucle locale et deux volumes propres à la restauration. Docker, Git, OpenSSL, gzip, les utilitaires GNU et Python 3 suffisent sur le poste.

```bash
: "${snapshot:?Indiquer le répertoire contenant SHA256SUMS}"
(cd "$snapshot" && sha256sum -c SHA256SUMS)
revision=$(cat "$snapshot/revision")
mkdir -p "$state_dir/recoveries"
work=$(mktemp -d "$state_dir/recoveries/restore.XXXXXXXX")
mkdir "$work/release" "$work/secrets"
git -C "$repo" archive "$revision" back front docker | tar -x -C "$work/release"
project="mdd-$(basename "$work" | tr '[:upper:].' '[:lower:]-')"
for file in root-password app-password; do
  openssl rand -hex -out "$work/secrets/$file" 32
done
printf 'MDD_MYSQL_SECRETS_DIR=%s\nMDD_API_UID=%s\nMDD_MYSQL_PORT=0\nMDD_HTTPS_PORT=0\n' \
  "$work/secrets" "$(id -u)" > "$work/compose.env"
target() (
  unset MDD_MYSQL_SECRETS_DIR MDD_API_UID MDD_MYSQL_PORT MDD_HTTPS_PORT
  engine compose -p "$project" --env-file "$work/compose.env" \
    -f "$work/release/docker/compose.yaml" -f "$recovery_file" "$@"
)
target config --format json | python3 -c '
import json, sys
config = json.load(sys.stdin)
expected = {sys.argv[1] + "_" + suffix for suffix in ("mysql-data", "web-data")}
assert {v["name"] for v in config["volumes"].values()} == expected' "$project"
for volume in "${project}_mysql-data" "${project}_web-data"; do
  if engine volume inspect "$volume" >/dev/null 2>&1; then
    echo "Volume déjà présent : $volume" >&2
    exit 1
  fi
done
target up -d --wait --wait-timeout 120 mysql
gzip -dc "$snapshot/mdd.sql.gz" | target run --rm --no-deps -T restore
target up -d --build --wait --wait-timeout 240 api web
target exec -T web cat /data/caddy/pki/authorities/local/root.crt > "$work/recovery-ca.crt"
address=$(target port web 443)
url="https://localhost:${address##*:}"
curl --fail --silent --show-error --cacert "$work/recovery-ca.crt" -H 'Accept: text/html' "$url/login" |
  grep -Fq '<app-root>'
printf 'Révision %s restaurée à %s (projet %s)\n' "$revision" "$url" "$project"
```

L’import exige un schéma vide. Il contrôle ensuite l’historique Flyway et les deux tables de session avant le démarrage de Spring. En cas d’import interrompu, conserver le diagnostic et recommencer le bloc de restauration sur un nouveau volume.

Approuver l’autorité de la pile restaurée dans le profil de démonstration, se reconnecter avec un compte créé avant la sauvegarde et vérifier un article d’un thème suivi. Pour le retour arrière, utiliser cette URL après validation du parcours. Conserver la pile précédente pour pouvoir rapprocher les écritures faites depuis la sauvegarde. Pour terminer un essai, exécuter `target down`. Le répertoire `$work` contient les sources, la configuration et les secrets associés aux volumes restaurés.
