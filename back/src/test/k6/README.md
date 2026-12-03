# Mesurer le fil d’articles

Le parcours mesuré est la lecture authentifiée de `GET /api/feed` en HTTPS via Caddy, Spring et MySQL. Pour comparer deux révisions, construire la pile de chacune et utiliser les mêmes versions de k6 et du scénario pour les deux. Le test vise uniquement la boucle locale et une base dédiée nommée `mdd_feed_test`.

[Consulter la comparaison du 28 novembre 2026](../../../docs/mesure-fil-2026-11-28.md)

## Exécution dans GitHub Actions

Le workflow **Feed load** démarre sur les PR et les changements de `main` qui touchent les chemins suivis du backend ou de sa pile. Pour lancer une mesure à la demande, utiliser **Actions → Feed load → Run workflow**. Télécharger l’artefact `feed-load` pour consulter `metrics.json` et les plans SQL ascendant et descendant. La révision mesurée figure dans le JSON. Les erreurs de lecture font échouer le job. La latence est archivée pendant 14 jours pour comparaison. [Workflow](../../../../.github/workflows/feed-load.yml)

## Préparer une révision

Depuis la racine du clone qui contient le test, ouvrir Bash sur un poste équipé de Docker Compose, Git, mise et OpenSSL. Installer le JDK de la fixture avec `(cd back && mise install)`, puis k6 avec `(cd back/src/test/k6 && mise install)`. Réserver le poste pendant les mesures. Chaque passage utilise une nouvelle base et une autorité TLS propre. Exécuter les commandes dans le même shell Bash dédié au passage. Si le moteur nécessite sudo, remplacer `engine_command=(docker)` par `engine_command=(sudo docker)`.

Pour afficher Spring et Hikari dans Grafana, exécuter `export MDD_BENCH_OBSERVE=1` dans ce shell avant le bloc suivant. Démarrer un seul banc observé à la fois sur ce réseau. La révision testée doit inclure l’endpoint Prometheus.

```bash
set -eu -o pipefail
umask 077
engine_command=(docker)
engine() { "${engine_command[@]}" "$@"; }
client_root=$(git rev-parse --show-toplevel)
revision=HEAD
MDD_BENCH_DIR=$(mktemp -d "${TMPDIR:-/tmp}/mdd-feed.XXXXXXXX")
MDD_BENCH_REVISION=$(git rev-parse --verify "$revision^{commit}")
export MDD_BENCH_DIR MDD_BENCH_REVISION
project="mdd-feed-$(basename "$MDD_BENCH_DIR" | tr '[:upper:].' '[:lower:]-')"
testid="$(date -u +%Y%m%dT%H%M%SZ)-${MDD_BENCH_REVISION:0:12}-${project##*-}"
mkdir "$MDD_BENCH_DIR/source" "$MDD_BENCH_DIR/secrets" "$MDD_BENCH_DIR/results"
git archive "$MDD_BENCH_REVISION" back docker front | tar -x -C "$MDD_BENCH_DIR/source"
for name in app-password root-password reader-password; do
  openssl rand -hex -out "$MDD_BENCH_DIR/secrets/$name" 32
done
printf 'MDD_MYSQL_SECRETS_DIR=%s\nMDD_API_UID=%s\nMDD_MYSQL_PORT=0\nMDD_HTTPS_PORT=0\nMDD_BENCH_PROJECT=%s\nMDD_BENCH_TEST_ID=%s\n' \
  "$MDD_BENCH_DIR/secrets" "$(id -u)" "$project" "$testid" > "$MDD_BENCH_DIR/compose.env"
bench_files=(-f "$MDD_BENCH_DIR/source/docker/compose.yaml" -f "$client_root/back/src/test/k6/compose.yaml")
if [ "${MDD_BENCH_OBSERVE:-0}" = 1 ]; then
  engine compose -f "$client_root/back/src/test/k6/observability/compose.yaml" up -d --wait
  bench_files+=(-f "$client_root/back/src/test/k6/compose.observability.yaml")
fi
compose() (
  unset MDD_BENCH_PROJECT MDD_MYSQL_SECRETS_DIR MDD_API_UID MDD_MYSQL_PORT MDD_HTTPS_PORT MDD_BENCH_TEST_ID
  engine compose -p "$project" --env-file "$MDD_BENCH_DIR/compose.env" \
    "${bench_files[@]}" "$@"
)
compose config -q
for volume in "${project}-mysql" "${project}-web"; do
  if engine volume inspect "$volume" >/dev/null 2>&1; then
    echo "Volume déjà présent : $volume" >&2
    exit 1
  fi
done
trap 'if [ -n "${collector_pid:-}" ]; then touch "$MDD_BENCH_DIR/collect.stop"; wait "$collector_pid" || :; fi; compose down' EXIT
compose up -d --build --wait --wait-timeout 240
compose exec -T web cat /data/caddy/pki/authorities/local/root.crt > "$MDD_BENCH_DIR/ca.crt"
MDD_BENCH_MYSQL_PORT=$(compose port mysql 3306 | cut -d: -f2)
MDD_BENCH_HTTPS_PORT=$(compose port web 443 | cut -d: -f2)
export MDD_BENCH_MYSQL_PORT MDD_BENCH_HTTPS_PORT
```

## Lancer la charge

Le test crée 20 comptes fictifs, trois thèmes et 10 000 articles. Les dates sont espacées d’une seconde depuis le 1ᵉʳ janvier 2026. Les thèmes et les auteurs alternent par identifiant. Chaque compte suit les thèmes 1 et 2, soit 6 667 articles visibles. Les mots de passe sont propres au passage.

Chaque lecteur ouvre sa session via l’API et lit la première page une fois dans chaque sens. Après cet échauffement, les 20 lecteurs démarrent ensemble. Pendant 60 secondes chacun alterne les tris ascendant et descendant en boucle fermée, avec une seule requête en vol. Pour chaque lecture, le `check` k6 vérifie le statut 200, les 20 identifiants attendus dans l’ordre et la présence d’une page suivante. Le test consigne séparément les erreurs HTTP, de transport et de contenu.

```bash
(cd "$client_root/back" && mise exec -- sh mvnw -B -Djacoco.skip=true -Dtest=FeedLoadFixtureIT test)
measure_status=0
(cd "$client_root/back/src/test/k6" && SSL_CERT_FILE="$MDD_BENCH_DIR/ca.crt" GODEBUG=http2client=0 \
  mise exec -- k6 run --address='' feed.js) || measure_status=$?
cat "$MDD_BENCH_DIR/results/metrics.json"
```

Le client k6 mesure en millisecondes le temps entre l’envoi et la réception du corps complet, en HTTP/1.1 comme le client Java historique. La médiane et le p95 k6 portent sur les pages valides. Le débit couvre la période de charge jusqu’à la dernière réponse, échauffement exclu. Le rapport conserve les erreurs HTTP, de transport et de contenu. Une erreur ou l’absence de lecture réussie fait échouer le test. [Scénario k6](feed.js) · [Préparation de la base](../java/com/openclassrooms/mddapi/k6/FeedLoadFixtureIT.java)

## Afficher les mesures dans Grafana

Depuis la racine du dépôt, démarrer la pile d’observation avant de lancer k6. Si Docker exige sudo, utiliser `sudo docker compose`. Les deux ports sont publiés sur la boucle locale. Grafana s’ouvre en lecture seule sans compte.

```bash
docker compose -f back/src/test/k6/observability/compose.yaml up -d --wait
```

Dans le shell du passage, après avoir préparé la base avec Maven, remplacer le lancement k6 du bloc précédent par celui-ci. Pour inclure le CPU et MySQL, lancer d’abord la [collecte de diagnostic](#collecter-le-cpu-et-les-requêtes-sql-du-banc). En mode VU constants, lancer aussi la [sonde k6/browser](#mesurer-le-clic-de-tri-pendant-la-charge) pour mesurer le navigateur. La sortie OpenTelemetry envoie les échantillons en HTTP directement à Prometheus pendant le test. k6 produit toujours `results/metrics.json` avec ses seuils habituels et publie les mêmes valeurs de synthèse à la fin. [Sortie OpenTelemetry de k6](https://grafana.com/docs/k6/latest/results-output/real-time/opentelemetry/) · [Récepteur OpenTelemetry de Prometheus](https://prometheus.io/docs/guides/opentelemetry/)

Le mode habituel utilise des VU constants. Pour un essai de capacité à 200 puis 280 itérations/s, définir `export MDD_BENCH_RATES=200,280` et `export MDD_BENCH_STAGE_SECONDS=120`. Après l’échauffement, chaque palier dure deux minutes et comprend 115 s de mesure stable. La durée minimale configurable d’un palier est de 25 s. Ajuster les débits demandés et le nombre de VU au poste. Une itération lance une lecture. En mode débit imposé, k6 préalloue autant de VU que le plafond, selon le nombre de lecteurs de la fixture.

Pour reproduire le passage à 60 VU, préparer la base avec `READERS = 60` dans une copie de travail isolée de la fixture, puis lancer k6 avec le `fixture.json` correspondant. Chaque lecteur ouvre une session pendant l’échauffement.

Pour qualifier un palier, renseigner `MDD_BENCH_MIN_RPS`, `MDD_BENCH_MAX_P95_MS`, `MDD_BENCH_MAX_ERRORS_PCT` et, avec un débit imposé, `MDD_BENCH_MAX_DROPPED_PCT`. Le verdict applique ces objectifs à la fenêtre stable. Les seuils de tableau laissent le statut k6 à ses seuils habituels. Répéter un passage à objectifs constants pour qualifier un débit soutenable.

```bash
printf 'Exécution Grafana : %s\n' "$testid"
measure_status=0
(cd "$client_root/back/src/test/k6" && SSL_CERT_FILE="$MDD_BENCH_DIR/ca.crt" GODEBUG=http2client=0 \
  MDD_BENCH_TEST_ID="$testid" \
  MDD_BENCH_INSTANCE="$project" \
  K6_OTEL_EXPORTER_PROTOCOL=http/protobuf K6_OTEL_HTTP_EXPORTER_INSECURE=true \
  K6_OTEL_HTTP_EXPORTER_ENDPOINT="127.0.0.1:${MDD_K6_PROMETHEUS_PORT:-9090}" \
  K6_OTEL_HTTP_EXPORTER_URL_PATH=/api/v1/otlp/v1/metrics K6_OTEL_EXPORT_INTERVAL=5s \
  K6_OTEL_SERVICE_NAME=k6 K6_OTEL_METRIC_PREFIX=k6_ \
  OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION=base2_exponential_bucket_histogram \
  mise exec -- k6 run --address='' --out opentelemetry --tag "testid=$testid" feed.js) || measure_status=$?
if [ -n "${browser_pid:-}" ]; then wait "$browser_pid" || measure_status=1; fi
if [ -n "${collector_pid:-}" ]; then touch "$MDD_BENCH_DIR/collect.stop"; wait "$collector_pid" || measure_status=1; fi
cat "$MDD_BENCH_DIR/results/metrics.json"
```

Ouvrir le [tableau Grafana](http://127.0.0.1:3000/d/mdd-k6-feed) et sélectionner l’identifiant sous **Exécution k6**. Choisir une période qui couvre le test et sa fin pour voir le résumé. Il reprend la révision Git, le nombre de lectures valides, leur débit moyen, leur p95 calculé par k6 sur le passage complet et les trois types d’erreurs du JSON.

Le graphe **Lectures/s et consigne** compare les débits validés et lancés sur des fenêtres de 20 s. En mode débit imposé, il affiche la consigne brute de chaque palier et les itérations non lancées par seconde sur la même fenêtre. Un écart temporaire entre lancées et validées peut venir de lectures dont la réponse arrive plus tard.

À côté des erreurs, les panneaux montrent les VU actifs, les VU libres estimés et le plafond. Le profil distingue la préallocation, le plafond et le pic d’activité échantillonné. Les deux panneaux par palier affichent le compteur natif `dropped_iterations` et la durée moyenne de l’itération complète pour le scénario. Cette durée comprend la lecture et sa validation. À 280 itérations/s avec un plafond de 60 VU, le budget de durée moyenne est d’environ 214 ms par itération pour tenir ce rythme. [Exécuteur à débit imposé](https://grafana.com/docs/k6/latest/using-k6/scenarios/executors/constant-arrival-rate/) · [Métriques intégrées de k6](https://grafana.com/docs/k6/latest/using-k6/metrics/reference/)

Les courbes de latence utilisent des fenêtres glissantes de 20 secondes. Les séries **p95 asc** et **p95 desc** distinguent les ordres de tri à partir du tag `order`. Le panneau Spring aligne le p95 des lectures k6 valides et celui des réponses HTTP 200 de `GET /api/feed`. Le volume Spring inclut aussi l’échauffement et les requêtes du navigateur. Les deux panneaux Hikari montrent les connexions actives et la capacité du pool, puis le nombre de demandes en attente. La collecte prend un échantillon toutes les cinq secondes.

Les repères marquent la fin de l’échauffement, le début des paliers et de leurs fenêtres stables, puis l’arrêt des nouvelles lectures. Le tableau suit les itérations prévues, démarrées et valides sur la fenêtre stable. Les réponses arrivées après cette fenêtre sont indiquées à part. Le p95 de palier vient directement des lectures valides terminées dans cette fenêtre. L’estimation des créneaux non lancés sur la fenêtre stable se lit à côté des volumes. Le compteur natif du panneau au-dessus couvre le palier complet.

Le panneau **MySQL · plafond serveur** affiche la valeur de `@@GLOBAL.max_connections` lue lors de la préparation du banc. La même valeur figure dans `metrics.json` sous `mysqlMaxConnections`. Les panneaux Hikari indiquent le nombre de connexions que l’API peut ouvrir. Pour voir le plafond serveur, sélectionner un passage préparé avec cette mesure et une période couvrant son démarrage.

Les ports hôte sont réglables côté Compose par `MDD_K6_GRAFANA_PORT` et `MDD_K6_PROMETHEUS_PORT`. En cas de changement, utiliser les mêmes ports dans les commandes et dans le navigateur. Depuis un éditeur connecté en SSH, transférer le port Grafana vers le poste avant d’ouvrir son adresse locale.

La pile d’observation a sa propre durée de vie. Une fois la pile du test arrêtée, les mesures restent consultables, y compris après redémarrage de Prometheus. Le volume `mdd-k6-observability_prometheus-data` conserve les séries selon la durée de rétention par défaut de Prometheus. Pour comparer deux révisions, utiliser le même mode de collecte sur les deux passages. Le suivi en direct ajoute du travail au poste qui exécute le test.

```bash
docker compose -f back/src/test/k6/observability/compose.yaml stop
```

### Collecter le CPU et les requêtes SQL du banc

Depuis le poste Linux qui exécute localement Docker et k6, avec Python 3 et cgroups v2, démarrer le bloc ci-dessous après la préparation de la base et avant le lancement k6 avec OpenTelemetry. Un seul banc utilise le réseau de collecte à la fois. Les séries distinguent l’environnement `mdd-local`, le projet Compose et l’instance. Dans Explore, rechercher les métriques `mdd_bench_host_cpu_seconds_total`, `mdd_bench_container_cpu_seconds_total` et `mdd_bench_sql_statements_total`. La fin du passage arrête la collecte. Un collecteur absent laisse les séries correspondantes sans donnée. [Compteurs CPU de Linux](https://docs.kernel.org/admin-guide/cgroup-v2.html) · [Compteurs SQL MySQL](https://dev.mysql.com/doc/refman/8.4/en/performance-schema-statement-summary-tables.html)

```bash
MDD_K6_PROMETHEUS_PORT="${MDD_K6_PROMETHEUS_PORT:-9090}" \
  python3 - "$project" "$(compose ps -q api)" "$(compose ps -q mysql)" "${engine_command[@]}" <<'PY' &
import json
import os
import re
import socket
import subprocess
import sys
import time
from pathlib import Path
from urllib.request import Request, urlopen

project, api, mysql, *docker = sys.argv[1:]
work = Path(os.environ['MDD_BENCH_DIR'])
endpoint = 'http://127.0.0.1:' + os.environ['MDD_K6_PROMETHEUS_PORT'] + '/api/v1/otlp/v1/metrics'
ticks = os.sysconf('SC_CLK_TCK')
host = socket.gethostname()
common = {'environment': 'mdd-local', 'bench_instance': project}

def scope(container):
    pid = subprocess.check_output([*docker, 'inspect', '--format', '{{.State.Pid}}', container], text=True, timeout=3).strip()
    group = next(line[3:] for line in Path(f'/proc/{pid}/cgroup').read_text().splitlines() if line.startswith('0::'))
    return Path('/sys/fs/cgroup') / group.lstrip('/')

groups = {'api': scope(api), 'mysql': scope(mysql)}
sql = """
SELECT DIGEST, DIGEST_TEXT, COUNT_STAR, SUM_ROWS_EXAMINED, SUM_TIMER_WAIT
FROM performance_schema.events_statements_summary_by_digest
WHERE SCHEMA_NAME = 'mdd_feed_test'
  AND DIGEST_TEXT LIKE 'SELECT %FROM `mdd_article`%JOIN `mdd_topic`%JOIN `mdd_account`%ORDER BY%LIMIT%'
"""
mysql_client = [*docker, 'exec', '-i', mysql, 'sh', '-c',
    'MYSQL_PWD="$(cat /run/secrets/mysql_root_password)" exec mysql -uroot --batch --skip-column-names']

def collect():
    timestamp = str(time.time_ns())
    metrics = {}

    def add(name, value, labels, counter=True):
        kind = 'sum' if counter else 'gauge'
        point = {'timeUnixNano': timestamp, 'asDouble': value, 'attributes': [
            {'key': key, 'value': {'stringValue': val}} for key, val in (common | labels).items()]}
        series = {'dataPoints': []}
        if counter:
            series.update(aggregationTemporality=2, isMonotonic=True)
        metrics.setdefault(name, {'name': name, kind: series})[kind]['dataPoints'].append(point)

    cpu = next(line for line in Path('/proc/stat').read_text().splitlines() if line.startswith('cpu '))
    counters = list(map(int, cpu.split()[1:9]))
    add('mdd_bench_host_cpu_seconds', sum(counters) / ticks, {'instance': host, 'mode': 'total'})
    add('mdd_bench_host_cpu_seconds', counters[3] / ticks, {'instance': host, 'mode': 'idle'})
    for service, directory in groups.items():
        labels = {'service': service, 'instance': f'{host}/{service}'}
        stat = dict(line.split() for line in (directory / 'cpu.stat').read_text().splitlines())
        add('mdd_bench_container_cpu_seconds', int(stat['usage_usec']) / 1e6, labels)
        for key in ['nr_periods', 'nr_throttled']:
            if key in stat:
                add('mdd_bench_container_cpu_' + key, int(stat[key]), labels)
        quota, period = (directory / 'cpu.max').read_text().split()
        if quota != 'max':
            add('mdd_bench_container_cpu_quota_cores', int(quota) / int(period), labels, counter=False)

    digests = {'ASC': [], 'DESC': []}
    for line in subprocess.check_output(mysql_client, input=sql, text=True, timeout=4).splitlines():
        digest, statement, count, rows, timer = line.split('\t')
        order_by = statement.upper().split('ORDER BY', 1)[1].split('LIMIT', 1)[0]
        directions = set(re.findall(r'\b(ASC|DESC)\b', order_by))
        if len(directions) <= 1:
            digests[next(iter(directions), 'ASC')].append((digest, count, rows, timer))
    for order, matches in digests.items():
        if len(matches) != 1:
            if matches:
                print(f'{order} : digests ambigus, examiner les instructions SQL', file=sys.stderr)
            continue
        digest, count, rows, timer = matches[0]
        labels = {'instance': f'{host}/mysql', 'digest': digest, 'ordre': order}
        add('mdd_bench_sql_statements', int(count), labels)
        add('mdd_bench_sql_rows_examined', int(rows), labels)
        add('mdd_bench_sql_seconds', int(timer) / 1e12, labels)

    resource = {'attributes': [{'key': 'service.name', 'value': {'stringValue': 'mdd-collector'}}]}
    body = {'resourceMetrics': [{'resource': resource, 'scopeMetrics': [{'metrics': list(metrics.values())}]}]}
    request = Request(endpoint, json.dumps(body).encode(), {'Content-Type': 'application/json'})
    with urlopen(request, timeout=4) as response:
        payload = response.read()
        rejected = json.loads(payload).get('partialSuccess', {}).get('rejectedDataPoints', 0) if payload else 0
        if int(rejected):
            raise RuntimeError('Prometheus a refusé une partie des métriques du banc')

while not (work / 'collect.stop').exists():
    start = time.monotonic()
    collect()
    time.sleep(max(0, 5 - time.monotonic() + start))
PY
collector_pid=$!
```

Les panneaux SQL divisent le débit des lignes examinées et celui du temps SQL par le nombre d’exécutions du même digest sur 20 s. Le digest couvre les jointures. Comparer ces valeurs aux plans `plan-ASC.txt` et `plan-DESC.txt` archivés avec la révision. Le CPU des conteneurs s’exprime en cœurs occupés. Pour diagnostiquer un palier manqué, comparer les itérations écartées, les VU et le CPU du générateur, puis rapprocher l’attente Hikari du temps SQL et du CPU des services.

Pour un essai avec quota CPU, consulter dans Prometheus `mdd_bench_container_cpu_quota_cores`, `mdd_bench_container_cpu_nr_throttled_total` et `mdd_bench_container_cpu_nr_periods_total`.

### Mesurer le clic de tri pendant la charge

La sonde facultative utilise le module navigateur de la version de k6 épinglée et un Chrome ou Chromium installé sur le poste. Si k6 ne détecte pas son emplacement, définir `K6_BROWSER_EXECUTABLE_PATH` avec le chemin absolu de l’exécutable. [Module k6/browser](https://grafana.com/docs/k6/latest/javascript-api/k6-browser/)

Après la préparation de la base, lancer ce bloc puis le bloc k6 avec OpenTelemetry ci-dessus. La sonde ouvre une session distincte sur `reader1` et attend le début du scénario à 20 utilisateurs constants. Son processus publie uniquement les durées de tri. Chaque point mesure le temps entre l’événement de clic et la première frame où le titre attendu est visible. Chromium partage le poste avec le générateur. Pour comparer des révisions, conserver la même sonde, la même version du navigateur et les mêmes dimensions.

```bash
(
  cd "$client_root/back/src/test/k6"
  MDD_BENCH_TEST_ID="$testid" MDD_K6_PROMETHEUS_PORT="${MDD_K6_PROMETHEUS_PORT:-9090}" \
    mise exec -- k6 run --address='' - <<'JS'
import { sleep } from 'k6';
import { browser } from 'k6/browser';
import http from 'k6/http';
import { Rate } from 'k6/metrics';

export const options = {
  scenarios: { probe: {
    executor: 'shared-iterations', vus: 1, iterations: 1, maxDuration: '3m',
    options: { browser: { type: 'chromium' } },
  } },
  thresholds: { probe_completed: ['rate==1'] },
};

const completed = new Rate('probe_completed');
const testid = __ENV.MDD_BENCH_TEST_ID;
const prometheus = `http://127.0.0.1:${__ENV.MDD_K6_PROMETHEUS_PORT}`;
const password = open(`${__ENV.MDD_BENCH_DIR}/secrets/reader-password`).trim();

function waitForLoad() {
  const query = `k6_feed_phase_start_ms{testid=${JSON.stringify(testid)},scenario="feed"} > 0`;
  const deadline = Date.now() + 60000;
  while (Date.now() < deadline) {
    const response = http.get(`${prometheus}/api/v1/query?query=${encodeURIComponent(query)}`, { timeout: '3s' });
    if (response.status !== 200) throw new Error(`Lecture Prometheus : HTTP ${response.status}`);
    const point = response.json().data.result[0];
    if (point) {
      const start = Number(point.value[1]);
      if (!(Date.now() - start < 45000)) throw new Error('Charge k6 trop avancée');
      return start + 50000;
    }
    sleep(1);
  }
  throw new Error('Début du scénario feed introuvable');
}

function publish(order, duration) {
  const dataPoints = [{
    asDouble: duration,
    timeUnixNano: `${Date.now()}000000`,
    attributes: Object.entries({ testid, order }).map(([key, stringValue]) => ({ key, value: { stringValue } })),
  }];
  const scopeMetrics = [{ metrics: [{ name: 'k6_feed_browser_sort_ms', gauge: { dataPoints } }] }];
  const response = http.post(`${prometheus}/api/v1/otlp/v1/metrics`, JSON.stringify({ resourceMetrics: [{ scopeMetrics }] }), {
    headers: { 'Content-Type': 'application/json', Accept: 'application/json' }, timeout: '3s',
  });
  if (response.status !== 200 || (response.body && Number(response.json().partialSuccess?.rejectedDataPoints) > 0)) {
    throw new Error(`Envoi de la durée de tri refusé (HTTP ${response.status})`);
  }
}

// Les deux horodatages sont pris sur l’horloge de la page, pendant le clic et le rendu.
async function measure(page, action, title) {
  const button = page.getByRole('button', { name: action, exact: true });
  await page.evaluate(({ action, title }) => {
    window.mddSortMs = null;
    const target = document.querySelector(`button[aria-label="${action}"]`);
    target.addEventListener('click', () => {
      const start = performance.now();
      function onFrame() {
        const heading = document.querySelector('article h2');
        if (heading?.textContent.trim() === title && heading.checkVisibility()) {
          window.mddSortMs = performance.now() - start;
        } else if (performance.now() - start < 5000) {
          requestAnimationFrame(onFrame);
        }
      }
      requestAnimationFrame(onFrame);
    }, { once: true, capture: true });
  }, { action, title });
  await button.click();
  await page.waitForFunction(() => Number.isFinite(window.mddSortMs), null, { timeout: 5000 });
  return page.evaluate(() => window.mddSortMs);
}

export default async function () {
  let page;
  let success = false;
  try {
    page = await browser.newPage({ viewport: { width: 1440, height: 900 }, ignoreHTTPSErrors: true });
    page.setDefaultTimeout(5000);
    await page.goto(`https://localhost:${__ENV.MDD_BENCH_HTTPS_PORT}/feed`);
    await page.getByLabel('E-mail ou nom d’utilisateur').fill('reader1');
    await page.getByLabel('Mot de passe', { exact: true }).fill(password);
    await page.getByRole('button', { name: 'Se connecter' }).click();
    await page.waitForFunction(() => document.querySelector('article h2')?.textContent.trim() === 'Article 10000');
    const until = waitForLoad();
    const sorts = [
      ['asc', 'Trier par date, du plus ancien au plus récent', 'Article 1'],
      ['desc', 'Trier par date, du plus récent au plus ancien', 'Article 10000'],
    ];
    let count = 0;
    while (Date.now() < until) {
      const [order, action, title] = sorts[count % sorts.length];
      const duration = await measure(page, action, title);
      publish(order, duration);
      console.log(`${order} : ${duration.toFixed(1)} ms`);
      count++;
      sleep(3);
    }
    success = count >= sorts.length;
  } finally {
    completed.add(success);
    if (page) await page.close();
  }
}
JS
) &
browser_pid=$!
```

Le bloc de charge attend les deux processus. Un tri manquant ou un échec de la sonde donne un statut de mesure en erreur. Dans Prometheus ou Grafana Explore, la requête `count_over_time(k6_feed_browser_sort_ms{testid="<identifiant du passage>"}[2m])` en fin de charge doit retourner une série `asc` et une série `desc`, chacune avec au moins un point. Le nom de la jauge et ses labels sont communs aux passages historiques.

## Afficher un essai de sessions et contributions

Pour un essai mixte à un seul palier, le tableau **Fil d’articles** affiche les sessions et contributions dans le résumé si le scénario publie les séries k6 habituelles pendant la charge. Le rapport mixte fournit alors le début du scénario dans `startMs`, la durée de montée dans `rampSeconds` et la durée moyenne d’une itération dans `meanIterationMs`. Les compteurs de départs manqués et d’échecs de vérification couvrent aussi la montée. Le verdict exige zéro pour les deux valeurs.

Le tableau **Sessions et contributions** permet de lire un passage archivé qui contient le bilan k6 et les courbes Spring. Dans les deux cas, le dossier `MDD_BENCH_DIR` doit contenir `results/mixed-metrics.json`, `results/persistence.tsv` et les bornes Unix en secondes dans `started` et `ended`. La commande suivante envoie la synthèse du passage à Prometheus et imprime son lien Grafana.

```bash
python3 - "$MDD_BENCH_DIR" <<'PY'
import json
import os
import sys
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import Request, urlopen

work = Path(sys.argv[1])
report = json.loads((work / 'results/mixed-metrics.json').read_text())
stored = dict(line.split() for line in (work / 'results/persistence.tsv').read_text().splitlines())
phase, = report['stages']
operations = phase['byOperation']
start = int((work / 'started').read_text())
end = int((work / 'ended').read_text())
testid = report['testid']
prometheus_port = os.getenv('MDD_K6_PROMETHEUS_PORT', '9090')
prometheus = f'http://127.0.0.1:{prometheus_port}'
if operations['article']['valid'] != int(stored['articles']) or operations['comment']['valid'] != int(stored['comments']):
    raise ValueError('Les contributions k6 et MySQL diffèrent')

def point(value, *, timestamp_ms=None, **labels):
    return {
        'asDouble': value,
        'timeUnixNano': str((end * 1000 if timestamp_ms is None else timestamp_ms) * 10**6),
        'attributes': [
            {'key': key, 'value': {'stringValue': str(content)}}
            for key, content in {'testid': testid, **labels}.items()
        ],
    }

def gauge(name, points):
    return {'name': name, 'gauge': {'dataPoints': points}}

summary = {'sessions': int(stored['active_sessions']), 'contributors': int(stored['contributors']),
           'dropped': phase['missed'], 'failures': phase['failures']}
if phase.get('startMs'):
    dashboard = 'mdd-k6-feed'
    feed = operations['feed']
    window = phase['stableSeconds']
    reads = phase['offeredReadsPerSecond']
    writes = phase['offeredWritesPerSecond']
    started_ms = phase['startMs']
    plateau_ms = started_ms + report['rampSeconds'] * 1000
    stop_ms = plateau_ms + phase['seconds'] * 1000
    planned = reads * phase['seconds']
    valid = round(feed['stablePerSecond'] * window)
    workers = report['requestWorkers']
    series = f'k6_vus{{testid="{testid}",job="k6"}}'
    query = urlencode({'query': f'max(max_over_time({series}[{end-start+5}s]))', 'time': end})
    with urlopen(f'{prometheus}/api/v1/query?{query}', timeout=10) as response:
        [peak] = json.load(response)['data']['result']
        peak = int(float(peak['value'][1]))
    values = {
        'Lectures valides': feed['valid'], 'Débit moyen (lectures/s)': feed['stablePerSecond'],
        'p95 du passage (ms)': feed['stableP95Ms'], 'Sessions utilisées': summary['sessions'],
        'Contributeurs distincts': summary['contributors'], 'Articles publiés': int(stored['articles']),
        'Commentaires publiés': int(stored['comments']), 'Départs manqués': summary['dropped'],
        'Échecs de vérification': summary['failures'],
    }
    status = 'Objectifs atteints' if not (summary['dropped'] or summary['failures']) else 'Objectifs manqués'
    consigne = f'{reads} lectures/s'
    metrics = [
        gauge('k6_feed_run_summary', [point(value, stat=name, revision=report['revision'])
                                      for name, value in values.items() if value is not None]),
        gauge('k6_feed_bench_info', [point(1, executor='ramping-arrival-rate',
                                     profil=f"{summary['sessions']} sessions · {consigne} et {writes:g} contributions/s",
                                     scenario_version='mixte', vu_prealloues=workers, vu_plafond=workers, vu_pic=peak,
                                     bench_instance=(work / 'project').read_text().strip(),
                                     objectifs='Zéro départ manqué et zéro échec de vérification')]),
        gauge('k6_feed_plateau_info', [point(1, palier='Mixte', consigne=consigne, duree=window,
                                        flux=f"{planned} → {feed['started']} → {valid}",
                                        debit=f"{feed['stablePerSecond']:.2f}", p95=feed['stableP95Ms'],
                                        erreurs=summary['failures'], non_lances=summary['dropped'],
                                        hors_fenetre=feed['valid'] - valid, bilan=status)]),
        gauge('k6_feed_plateau_stat', [
            point(value, scenario='Mixte', stat=stat, consigne=consigne)
            for stat, value in [('non_lancees', summary['dropped']), ('duree_moyenne_ms', phase['meanIterationMs'])]
            if value is not None
        ]),
        gauge('k6_feed_event', [point(1, timestamp_ms=time, event=label) for time, label in [
            (started_ms, 'Début de la montée'), (plateau_ms, 'Début du palier mixte'), (stop_ms, 'Fin des départs'),
        ]]),
        gauge('k6_feed_target_rate', [point(reads, timestamp_ms=time) for time in range(plateau_ms, stop_ms, 1000)]
              + [point(0, timestamp_ms=stop_ms)]),
    ]
else:
    dashboard = 'mdd-k6-sessions'
    rows = []
    for key, name in [('feed', 'Lectures du fil'), ('article', 'Articles'), ('comment', 'Commentaires')]:
        op = operations[key]
        p95 = op['stableP95Ms']
        rows.append(point(1, operation=name, valides=op['valid'], debit=f"{op['stablePerSecond']:.2f}",
                          p95=f'{p95:.1f}' if p95 is not None else '—'))
    metrics = [
        gauge('mdd_k6_session_summary', [point(value, stat=stat, revision=report['revision'])
                                         for stat, value in summary.items()]),
        gauge('mdd_k6_session_operation_info', rows),
    ]
body = {'resourceMetrics': [{'scopeMetrics': [{'metrics': metrics}]}]}
endpoint = f'{prometheus}/api/v1/otlp/v1/metrics'
request = Request(endpoint, json.dumps(body).encode(), {'Content-Type': 'application/json'})
with urlopen(request, timeout=10) as response:
    payload = response.read()
    rejected = json.loads(payload).get('partialSuccess', {}).get('rejectedDataPoints', 0) if payload else 0
    if int(rejected):
        raise RuntimeError('Prometheus a refusé une partie de la synthèse')
grafana_port = os.getenv('MDD_K6_GRAFANA_PORT', '3000')
query = urlencode({'var-testid': testid, 'from': (start - 5) * 1000, 'to': (end + 10) * 1000})
print(f'http://127.0.0.1:{grafana_port}/d/{dashboard}?{query}')
PY
```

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
