# Mesurer le fil d’articles

Le parcours mesuré est la lecture authentifiée de `GET /api/feed` en HTTPS via Caddy, Spring et MySQL. Pour comparer deux révisions, construire la pile de chacune et utiliser les mêmes versions de k6 et du scénario pour les deux. Le test vise uniquement la boucle locale et une base dédiée nommée `mdd_feed_test`.

[Consulter la comparaison du 28 novembre 2026](../../../docs/mesure-fil-2026-11-28.md)

## Exécution dans GitHub Actions

Le workflow **Feed load** démarre sur les PR et les changements de `main` qui touchent les chemins suivis du backend ou de sa pile. Pour lancer une mesure à la demande, utiliser **Actions → Feed load → Run workflow**. Télécharger l’artefact `feed-load` pour consulter `metrics.json` et les plans SQL ascendant et descendant. La révision mesurée figure dans le JSON. Les erreurs de lecture font échouer le job. La latence est archivée pendant 14 jours pour comparaison. [Workflow](../../../../.github/workflows/feed-load.yml)

## Préparer une révision

Depuis la racine du clone qui contient le test, ouvrir Bash sur un poste équipé de Docker Compose, Git, mise et OpenSSL. Installer le JDK de la fixture avec `(cd back && mise install)`, puis k6 avec `(cd back/src/test/k6 && mise install)`. Réserver le poste pendant les mesures. Chaque passage utilise une nouvelle base et une autorité TLS propre. Exécuter les trois blocs dans le même shell Bash dédié au passage. Si le moteur nécessite sudo, définir `engine() { sudo docker "$@"; }` à la place de la définition ci-dessous.

```bash
set -eu -o pipefail
umask 077
engine() { docker "$@"; }
client_root=$(git rev-parse --show-toplevel)
revision=a19666b
MDD_BENCH_DIR=$(mktemp -d "${TMPDIR:-/tmp}/mdd-feed.XXXXXXXX")
MDD_BENCH_REVISION=$(git rev-parse --verify "$revision^{commit}")
export MDD_BENCH_DIR MDD_BENCH_REVISION
project="mdd-feed-$(basename "$MDD_BENCH_DIR" | tr '[:upper:].' '[:lower:]-')"
mkdir "$MDD_BENCH_DIR/source" "$MDD_BENCH_DIR/secrets" "$MDD_BENCH_DIR/results"
git archive "$MDD_BENCH_REVISION" back docker front | tar -x -C "$MDD_BENCH_DIR/source"
for name in app-password root-password reader-password; do
  openssl rand -hex -out "$MDD_BENCH_DIR/secrets/$name" 32
done
printf 'MDD_MYSQL_SECRETS_DIR=%s\nMDD_API_UID=%s\nMDD_MYSQL_PORT=0\nMDD_HTTPS_PORT=0\nMDD_BENCH_PROJECT=%s\n' \
  "$MDD_BENCH_DIR/secrets" "$(id -u)" "$project" > "$MDD_BENCH_DIR/compose.env"
compose() (
  unset MDD_BENCH_PROJECT MDD_MYSQL_SECRETS_DIR MDD_API_UID MDD_MYSQL_PORT MDD_HTTPS_PORT
  engine compose -p "$project" --env-file "$MDD_BENCH_DIR/compose.env" \
    -f "$MDD_BENCH_DIR/source/docker/compose.yaml" -f "$client_root/back/src/test/k6/compose.yaml" "$@"
)
compose config -q
for volume in "${project}-mysql" "${project}-web"; do
  if engine volume inspect "$volume" >/dev/null 2>&1; then
    echo "Volume déjà présent : $volume" >&2
    exit 1
  fi
done
trap 'compose down' EXIT
compose up -d --build --wait --wait-timeout 240
compose exec -T web cat /data/caddy/pki/authorities/local/root.crt > "$MDD_BENCH_DIR/ca.crt"
MDD_BENCH_MYSQL_PORT=$(compose port mysql 3306 | cut -d: -f2)
MDD_BENCH_HTTPS_PORT=$(compose port web 443 | cut -d: -f2)
export MDD_BENCH_MYSQL_PORT MDD_BENCH_HTTPS_PORT
```

## Lancer la charge

Le test crée 20 comptes fictifs, trois thèmes et 10 000 articles. Les dates sont espacées d’une seconde depuis le 1ᵉʳ janvier 2026. Les thèmes et les auteurs alternent par identifiant. Chaque compte suit les thèmes 1 et 2, soit 6 667 articles visibles. Les mots de passe sont propres au passage.

Chaque lecteur ouvre sa session via l’API et lit la première page une fois dans chaque sens. Après cet échauffement, les 20 lecteurs démarrent ensemble. Pendant 60 secondes chacun alterne les tris ascendant et descendant en boucle fermée, avec une seule requête en vol. Une réponse réussie a le statut 200, les 20 identifiants attendus dans l’ordre et une page suivante. Le test consigne séparément les erreurs HTTP, de transport et de contenu.

```bash
(cd "$client_root/back" && mise exec -- sh mvnw -B -Djacoco.skip=true -Dtest=FeedLoadFixtureIT test)
measure_status=0
(cd "$client_root/back/src/test/k6" && SSL_CERT_FILE="$MDD_BENCH_DIR/ca.crt" GODEBUG=http2client=0 \
  mise exec -- k6 run --address='' feed.js) || measure_status=$?
cat "$MDD_BENCH_DIR/results/metrics.json"
```

Le client k6 mesure en millisecondes le temps entre l’envoi et la réception du corps complet, en HTTP/1.1 comme le client Java historique. La médiane et le p95 k6 portent sur les pages valides. Le débit couvre la période de charge jusqu’à la dernière réponse, échauffement exclu. Le rapport conserve les erreurs HTTP, de transport et de contenu. Une erreur ou l’absence de lecture réussie fait échouer le test. [Scénario k6](feed.js) · [Préparation de la base](../java/com/openclassrooms/mddapi/k6/FeedLoadFixtureIT.java)

## Archiver les plans et comparer

MySQL conserve un exemple du SQL exécuté pour chaque forme de requête. Après la charge, reprendre les deux tris réellement observés dans cette base et exécuter `EXPLAIN ANALYZE` pour chacun. Une sélection ambiguë ou absente fait échouer la commande. Si la requête évolue au point de changer sa forme, vérifier le SQL de la nouvelle révision et adapter le filtre à sa requête de lecture. [Requête du fil](../../main/java/com/openclassrooms/mddapi/publishing/PublishedArticles.java)

```bash
for order in ASC DESC; do
  compose exec -T mysql sh -c 'MYSQL_PWD="$(cat /run/secrets/mysql_root_password)" exec mysql -uroot -D mdd_feed_test --batch --raw --skip-column-names' \
    > "$MDD_BENCH_DIR/results/plan-$order.txt" <<SQL
SET @sample = (SELECT QUERY_SAMPLE_TEXT FROM performance_schema.events_statements_summary_by_digest
  WHERE SCHEMA_NAME = DATABASE() AND DIGEST_TEXT LIKE 'SELECT %'
  AND DIGEST_TEXT LIKE '%FROM \`mdd_article\`%' AND DIGEST_TEXT LIKE '%ORDER BY% $order %');
SELECT @sample;
SET @plan = CONCAT('EXPLAIN ANALYZE ', @sample);
START TRANSACTION READ ONLY;
PREPARE feed_plan FROM @plan;
EXECUTE feed_plan;
DEALLOCATE PREPARE feed_plan;
COMMIT;
SQL
done
engine version --format '{{.Server.Version}}' > "$MDD_BENCH_DIR/results/docker-version.txt"
compose images > "$MDD_BENCH_DIR/results/images.txt"
compose down
trap - EXIT
printf 'Mesures et plans : %s\n' "$MDD_BENCH_DIR/results"
test "$measure_status" -eq 0
```

Recommencer depuis le premier bloc avec la seconde révision (par exemple `revision=6607f8d`), dans un nouveau répertoire temporaire, sur la même machine. Conserver les deux dossiers `results/`. Comparer d’abord les erreurs et le nombre de lectures, puis la médiane, le p95 et le débit. Dans les plans, relever les index, les lignes réellement lues avant le tri et les lignes rendues par `LIMIT`. Après une modification de requête ou d’index, reprendre la révision parente et la candidate avec ce même jeu de données. Répéter les paires en alternant leur ordre pour estimer la variabilité avant de choisir un seuil de latence bloquant.
