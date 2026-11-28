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
const windowSeconds = 60;
const request = { timeout: '10s', redirects: 0 };
const successes = new Counter('feed_success');
const latency = new Trend('feed_latency', true);
const elapsed = new Gauge('feed_elapsed_ms');
const failures = {
  http: new Counter('feed_http_errors'),
  transport: new Counter('feed_transport_errors'),
  invalidPage: new Counter('feed_invalid_pages'),
};

export const options = {
  scenarios: { feed: { executor: 'constant-vus', vus: fixture.clients, duration: `${windowSeconds}s`, gracefulStop: '15s' } },
  summaryTrendStats: ['med', 'p(95)'],
  thresholds: {
    feed_success: ['count>0'],
    feed_http_errors: ['count==0'],
    feed_transport_errors: ['count==0'],
    feed_invalid_pages: ['count==0'],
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
  for (const counter of Object.values(failures)) counter.add(0);
  return sessions;
}

export default function (sessions) {
  const order = execution.vu.iterationInScenario % 2 === 0 ? 'asc' : 'desc';
  const start = Date.now();
  const response = readPage(order, sessions[execution.vu.idInTest - 1]);
  const duration = Date.now() - start;
  const error = pageError(response, order);
  if (error) {
    failures[error].add(1);
  } else {
    successes.add(1);
    latency.add(duration);
  }
  elapsed.add(Date.now() - execution.scenario.startTime);
}

export function handleSummary(data) {
  const metrics = data.metrics;
  const count = name => metrics[name]?.values.count ?? 0;
  const success = count('feed_success');
  const elapsedSeconds = (metrics.feed_elapsed_ms?.values.max ?? 0) / 1000;
  const report = {
    revision: __ENV.MDD_BENCH_REVISION, ...fixture, windowSeconds, elapsedSeconds,
    success, successPerSecond: elapsedSeconds ? success / elapsedSeconds : 0,
    errors: { http: count('feed_http_errors'), transport: count('feed_transport_errors'), invalidPage: count('feed_invalid_pages') },
    p50Ms: metrics.feed_latency?.values.med ?? null,
    p95Ms: metrics.feed_latency?.values['p(95)'] ?? null,
  };
  const json = JSON.stringify(report, null, 2) + '\n';
  return { stdout: json, [directory + '/results/metrics.json']: json };
}
