import { check } from 'k6';
import http from 'k6/http';
import execution from 'k6/execution';
import { Counter, Gauge, Trend } from 'k6/metrics';

const directory = __ENV.MDD_BENCH_DIR;
const fixture = JSON.parse(open(directory + '/fixture.json'));
const password = open(directory + '/secrets/reader-password').trim();
const port = Number(__ENV.MDD_BENCH_HTTPS_PORT);
if (!Number.isInteger(port) || port < 1 || port > 65535) {
  throw new Error('Expected the HTTPS port of the local test stack');
}
const api = `https://localhost:${port}/api`;
const scenarioVersion = '3';
const rates = (__ENV.MDD_BENCH_RATES || '').split(',').filter(Boolean).map(Number);
const plateauSeconds = Number(__ENV.MDD_BENCH_STAGE_SECONDS || 25);
const stableDelay = 5;
const gapSeconds = 7;
if (rates.some(rate => !Number.isInteger(rate) || rate <= 0)
    || !Number.isInteger(plateauSeconds) || plateauSeconds < 25) {
  throw new Error('Expected positive integer arrival rates and stages of at least 25 seconds');
}
const phases = rates.length
  ? rates.map((target, index) => ({ name: `palier_${index + 1}`, target, seconds: plateauSeconds, offset: index * (plateauSeconds + gapSeconds) }))
  : [{ name: 'feed', target: null, seconds: 60, offset: 0 }];
const windowSeconds = phases.reduce((total, phase) => total + phase.seconds, 0);
const executor = rates.length ? 'constant-arrival-rate' : 'constant-vus';
const criteria = {
  minRps: Number(__ENV.MDD_BENCH_MIN_RPS || NaN),
  maxP95Ms: Number(__ENV.MDD_BENCH_MAX_P95_MS || NaN),
  maxErrorsPct: Number(__ENV.MDD_BENCH_MAX_ERRORS_PCT || NaN),
  maxDroppedPct: Number(__ENV.MDD_BENCH_MAX_DROPPED_PCT || NaN),
};
const request = { timeout: '10s', redirects: 0 };
const successes = new Counter('feed_success');
const readsStarted = new Counter('feed_reads_started');
const latency = new Trend('feed_latency', true);
const elapsed = new Gauge('feed_elapsed_ms');
const warmupEnd = new Gauge('feed_warmup_end_ms');
const phaseStart = new Gauge('feed_phase_start_ms');
const stableStarted = new Counter('feed_stable_started');
const stableValid = new Counter('feed_stable_valid');
const stableErrors = new Counter('feed_stable_errors');
const stableLatency = new Trend('feed_stable_latency', true);
const mysqlMaxConnections = new Gauge('feed_mysql_max_connections');
const failures = {
  http: new Counter('feed_http_errors'),
  transport: new Counter('feed_transport_errors'),
  invalidPage: new Counter('feed_invalid_pages'),
};

export const options = {
  setupTimeout: '90s',
  scenarios: Object.fromEntries(phases.map(phase => [phase.name, {
    executor, duration: `${phase.seconds}s`, startTime: `${phase.offset}s`,
    gracefulStop: phase.target === null ? '15s' : '5s',
    ...(phase.target === null ? { vus: fixture.clients } : {
      rate: phase.target, timeUnit: '1s', preAllocatedVUs: fixture.clients, maxVUs: fixture.clients,
    }),
  }])),
  summaryTrendStats: ['avg', 'med', 'p(95)'],
  thresholds: {
    feed_success: ['count>0'],
    feed_http_errors: ['count==0'],
    feed_transport_errors: ['count==0'],
    feed_invalid_pages: ['count==0'],
    ...Object.fromEntries(phases.flatMap(({ name, target }) => [
      ...['feed_phase_start_ms', 'feed_elapsed_ms'].map(metric => [`${metric}{scenario:${name}}`, ['value>=0']]),
      ...['feed_stable_started', 'feed_stable_valid', 'feed_stable_errors']
        .map(metric => [`${metric}{scenario:${name}}`, ['count>=0']]),
      [`feed_stable_latency{scenario:${name}}`, ['p(95)>=0']],
      [`iteration_duration{scenario:${name}}`, ['avg>=0']],
      ...(target === null ? [] : [[`dropped_iterations{scenario:${name}}`, ['count>=0']]]),
    ])),
  },
};

const visible = Array.from({ length: fixture.articles }, (_, i) => i + 1).filter(id => id % 3 !== 0);
const expected = { asc: visible.slice(0, 20), desc: visible.slice(-20).reverse() };

function readPage(order, session) {
  return http.get(`${api}/feed?page=0&size=20&order=${order}`, {
    ...request,
    cookies: { SESSION: { value: session, replace: true } },
  });
}

function pageError(response, order) {
  if (response.status === 0) return 'transport';
  if (response.status !== 200) return 'http';
  let page;
  try {
    page = response.json();
  } catch {
    return 'invalidPage';
  }
  const valid = page?.page === 0 && page.size === 20 && page.hasNext === true
    && Array.isArray(page.items) && page.items.length === 20
    && page.items.every((item, i) => item?.id === expected[order][i]);
  return valid ? null : 'invalidPage';
}

export function setup() {
  const sessions = [];
  for (let reader = 1; reader <= fixture.clients; reader++) {
    const jar = new http.CookieJar();
    const csrf = http.get(api + '/csrf', { ...request, jar });
    if (csrf.status !== 200) throw new Error(`CSRF for reader ${reader}: HTTP ${csrf.status}`);
    if (csrf.proto !== 'HTTP/1.1') throw new Error('Set GODEBUG=http2client=0 to run the HTTP/1.1 benchmark');
    const login = http.post(api + '/session', JSON.stringify({ identifier: 'reader' + reader, password }), {
      ...request, jar, headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': csrf.json('token') },
    });
    const session = jar.cookiesForURL(api + '/feed').SESSION?.[0];
    if (login.status !== 204 || !session) throw new Error(`Login for reader ${reader}: HTTP ${login.status}`);
    for (const order of ['asc', 'desc']) {
      const error = pageError(readPage(order, session), order);
      if (error) throw new Error(`Warm-up for reader ${reader} (${order}): ${error}`);
    }
    sessions.push(session);
  }
  successes.add(0);
  if (Number.isInteger(fixture.mysqlMaxConnections)) mysqlMaxConnections.add(fixture.mysqlMaxConnections);
  for (const counter of Object.values(failures)) counter.add(0);
  warmupEnd.add(Date.now());
  return sessions;
}

export default function (sessions) {
  const order = execution.vu.iterationInScenario % 2 === 0 ? 'asc' : 'desc';
  const phase = phases.find(({ name }) => name === execution.scenario.name);
  const phaseStartMs = execution.scenario.startTime;
  if (execution.scenario.iterationInTest === 0) phaseStart.add(phaseStartMs);
  readsStarted.add(1);
  const start = Date.now();
  const limit = phaseStartMs + phase.seconds * 1000;
  const inStableWindow = start >= phaseStartMs + stableDelay * 1000 && start < limit;
  if (inStableWindow) stableStarted.add(1);
  const response = readPage(order, sessions[execution.vu.idInTest - 1]);
  const finished = Date.now();
  const duration = finished - start;
  const completedInWindow = inStableWindow && finished < limit;
  const error = pageError(response, order);
  if (check(error, { 'feed page is valid': failure => failure === null })) {
    successes.add(1);
    latency.add(duration, { order });
    if (completedInWindow) {
      stableValid.add(1);
      stableLatency.add(duration);
    }
  } else {
    failures[error].add(1);
    if (completedInWindow) stableErrors.add(1);
  }
  elapsed.add(Date.now() - execution.scenario.startTime);
}

function publishSummary(report) {
  const testid = __ENV.MDD_BENCH_TEST_ID;
  const endpoint = __ENV.K6_OTEL_HTTP_EXPORTER_ENDPOINT;
  const path = __ENV.K6_OTEL_HTTP_EXPORTER_URL_PATH;
  if (!testid || !endpoint || !path) return;

  const values = {
    'Lectures valides': report.success,
    'Débit moyen (lectures/s)': report.successPerSecond,
    'p95 du passage (ms)': report.p95Ms,
    'Erreurs HTTP': report.errors.http,
    'Erreurs de transport': report.errors.transport,
    'Erreurs de contenu': report.errors.invalidPage,
    'Durée du débit (s)': report.elapsedSeconds,
    'Durée observée (s)': report.observedSeconds,
    'Articles': report.articles,
  };
  const now = Date.now();
  const point = (asDouble, labels = {}, timestamp = now) => ({
    timeUnixNano: `${timestamp}000000`, asDouble,
    attributes: Object.entries({ testid, ...labels }).map(([key, value]) => ({ key, value: { stringValue: String(value) } })),
  });
  const gauge = (name, dataPoints) => ({ name, gauge: { dataPoints } });
  const summary = Object.entries(values).filter(([, value]) => value !== null)
    .map(([stat, value]) => point(value, { revision: report.revision, stat }));
  const brief = value => Number.isFinite(value) ? value.toFixed(2) : 'À définir';
  const info = point(1, {
    executor, profil: rates.length ? `${rates.join(' → ')} it/s` : `${report.clients} VU`,
    scenario_version: scenarioVersion, bench_instance: __ENV.MDD_BENCH_INSTANCE || '',
    vu_prealloues: report.preAllocatedVUs ?? '—', vu_plafond: report.maxVUs, vu_pic: report.peakActiveVUs ?? '—',
    objectifs: `Débit ≥ ${brief(criteria.minRps)} · p95 ≤ ${brief(criteria.maxP95Ms)} ms · erreurs ≤ ${brief(criteria.maxErrorsPct)} % · créneaux non lancés ≤ ${brief(criteria.maxDroppedPct)} %`,
  });
  const row = report.plateaux.map(({ name, target, seconds, planned, started, valid, validPerSecond, p95Ms, errors, dropped, outsideWindow, status }) => point(1, {
    palier: name, consigne: target === null ? `${report.clients} VU` : `${target} it/s`,
    duree: seconds, debit: validPerSecond.toFixed(2), p95: p95Ms === null ? 'Mesure absente' : p95Ms.toFixed(1),
    flux: `${planned ?? '—'} → ${started} → ${valid}`,
    erreurs: errors, non_lances: dropped ?? '—', hors_fenetre: outsideWindow, bilan: status,
  }));
  const phaseStats = report.plateaux.flatMap(phase => {
    const labels = { scenario: phase.name, consigne: phase.target === null ? `${report.clients} VU` : `${phase.target} it/s` };
    return Object.entries({ non_lancees: phase.droppedIterations, duree_moyenne_ms: phase.meanIterationMs })
      .filter(([, value]) => value !== null)
      .map(([stat, value]) => point(value, { ...labels, stat }));
  });
  const events = report.warmupEndMs ? [point(1, { event: 'Fin de l’échauffement' }, report.warmupEndMs)] : [];
  const targets = [];
  for (const { name, target, startMs, stopMs } of report.plateaux) {
    if (!startMs) continue;
    events.push(point(1, { event: `Début ${name}${target === null ? '' : ` · ${target} it/s`}` }, startMs));
    events.push(point(1, { event: `Début fenêtre stable · ${name}` }, startMs + stableDelay * 1000));
    events.push(point(1, { event: `Fin des nouvelles lectures · ${name}` }, stopMs));
    if (target !== null) {
      for (let time = startMs; time < stopMs; time += 1000) targets.push(point(target, {}, time));
      targets.push(point(0, {}, stopMs));
    }
  }
  const metrics = [gauge('k6_feed_run_summary', summary), gauge('k6_feed_bench_info', [info]),
    gauge('k6_feed_plateau_info', row), gauge('k6_feed_plateau_stat', phaseStats),
    gauge('k6_feed_event', events), gauge('k6_feed_target_rate', targets)];
  const body = JSON.stringify({
    resourceMetrics: [{
      resource: { attributes: [{ key: 'service.name', value: { stringValue: 'k6' } }] },
      scopeMetrics: [{ metrics: metrics.filter(metric => metric.gauge.dataPoints.length) }],
    }],
  });
  const response = http.post(`http://${endpoint}${path}`, body, { ...request, headers: { 'Content-Type': 'application/json' } });
  if (response.status !== 200) console.warn(`Prometheus rejected the run summary: HTTP ${response.status}`);
}

export function handleSummary(data) {
  const metrics = data.metrics;
  const count = name => metrics[name]?.values.count ?? 0;
  const success = count('feed_success');
  const elapsedSeconds = rates.length ? windowSeconds : (metrics.feed_elapsed_ms?.values.max ?? 0) / 1000;
  const plateaux = phases.map(({ name, target, seconds }) => {
    const filter = `{scenario:${name}}`;
    const startMs = metrics['feed_phase_start_ms' + filter]?.values.value ?? 0;
    const activeSeconds = seconds - stableDelay;
    const started = count('feed_stable_started' + filter);
    const valid = count('feed_stable_valid' + filter);
    const errors = count('feed_stable_errors' + filter);
    const outsideWindow = started - valid - errors;
    const p95Ms = valid ? metrics['feed_stable_latency' + filter]?.values['p(95)'] ?? null : null;
    const planned = target === null ? null : target * activeSeconds;
    const dropped = planned === null ? null : Math.max(0, planned - started);
    const droppedIterations = target !== null && startMs ? count('dropped_iterations' + filter) : null;
    const meanIterationMs = metrics['iteration_duration' + filter]?.values.avg ?? null;
    const validPerSecond = valid / activeSeconds;
    const configured = [criteria.minRps, criteria.maxP95Ms, criteria.maxErrorsPct,
      ...(dropped === null ? [] : [criteria.maxDroppedPct])].every(Number.isFinite);
    let status = 'À évaluer';
    if (!startMs || p95Ms === null || !started) status = 'Mesure absente';
    else if (configured) {
      const passed = validPerSecond >= criteria.minRps && p95Ms <= criteria.maxP95Ms
        && 100 * errors / (valid + errors) <= criteria.maxErrorsPct
        && (dropped === null || 100 * dropped / planned <= criteria.maxDroppedPct);
      status = passed ? 'Objectifs atteints' : 'Objectifs manqués';
    }
    return { name, target, seconds: activeSeconds, startMs, stopMs: startMs ? startMs + seconds * 1000 : 0,
      planned, started, valid, validPerSecond, errors, outsideWindow, p95Ms, dropped, droppedIterations, meanIterationMs, status };
  });
  const measured = plateaux.filter(phase => phase.startMs);
  const observedSeconds = measured.length ? (Math.max(...measured.map(({ name, startMs }) =>
    startMs + (metrics[`feed_elapsed_ms{scenario:${name}}`]?.values.max ?? 0))) - measured[0].startMs) / 1000 : null;
  const report = {
    revision: __ENV.MDD_BENCH_REVISION, ...fixture, windowSeconds, elapsedSeconds, observedSeconds,
    executor, scenarioVersion, rates, criteria, plateaux, warmupEndMs: metrics.feed_warmup_end_ms?.values.value ?? 0,
    preAllocatedVUs: rates.length ? fixture.clients : null, maxVUs: fixture.clients, peakActiveVUs: metrics.vus?.values.max ?? null,
    success, successPerSecond: elapsedSeconds ? success / elapsedSeconds : 0,
    errors: { http: count('feed_http_errors'), transport: count('feed_transport_errors'), invalidPage: count('feed_invalid_pages') },
    p50Ms: metrics.feed_latency?.values.med ?? null,
    p95Ms: metrics.feed_latency?.values['p(95)'] ?? null,
  };
  publishSummary(report);
  const json = JSON.stringify(report, null, 2) + '\n';
  return { stdout: json, [directory + '/results/metrics.json']: json };
}
