package com.openclassrooms.mddapi;

import java.io.IOException;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/** Manual HTTPS benchmark for a newly deployed, isolated Compose stack. */
class FeedLoadIT {
    private static final int READERS = 20;
    private static final Duration WINDOW = Duration.ofSeconds(60);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<Integer> VISIBLE = IntStream.rangeClosed(1, 10_000)
            .filter(id -> id % 3 != 0).boxed().toList();
    private final Path directory = Path.of(System.getenv("MDD_BENCH_DIR"));
    private final URI base = URI.create("https://localhost:" + port("MDD_BENCH_HTTPS_PORT"));

    @Test
    void measuresTheFirstPageInBothOrders() throws Exception {
        var password = UUID.randomUUID().toString();
        String mysql = seedDatabase(password);
        var start = new AtomicLong();
        var barrier = new CyclicBarrier(READERS, () -> start.set(System.nanoTime()));
        var all = new Samples();
        Instant timestamp = Instant.now();
        double elapsed;
        try (var client = localClient(); var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var readers = new ArrayList<Future<Samples>>();
            var cookies = new ArrayList<String>();
            for (int id = 1; id <= READERS; id++) {
                String cookie = login(client, id, password);
                cookies.add(cookie);
                var warmup = new Samples();
                readPage(client, cookie, true, warmup);
                readPage(client, cookie, false, warmup);
                assertThat(warmup.errors).as("warm-up for reader %d", id).isEmpty();
            }
            for (String cookie : cookies) {
                readers.add(pool.submit(() -> {
                    var samples = new Samples();
                    barrier.await();
                    boolean ascending = true;
                    while (System.nanoTime() - start.get() < WINDOW.toNanos()) {
                        readPage(client, cookie, ascending, samples);
                        ascending = !ascending;
                    }
                    return samples;
                }));
            }
            for (var reader : readers) {
                var samples = reader.get();
                all.latencies.addAll(samples.latencies);
                samples.errors.forEach((key, count) -> all.errors.merge(key, count, Integer::sum));
            }
            elapsed = (System.nanoTime() - start.get()) / 1e9;
        }
        all.latencies.sort(Long::compare);
        var report = JSON.createObjectNode();
        report.put("revision", System.getenv("MDD_BENCH_REVISION")).put("startedUtc", timestamp.toString())
                .put("java", Runtime.version().toString()).put("mysql", mysql)
                .put("availableProcessors", Runtime.getRuntime().availableProcessors())
                .put("clients", READERS).put("articles", 10_000).put("windowSeconds", WINDOW.toSeconds())
                .put("elapsedSeconds", elapsed).put("success", all.latencies.size())
                .put("successPerSecond", all.latencies.size() / elapsed);
        report.set("errors", JSON.valueToTree(all.errors));
        if (!all.latencies.isEmpty()) {
            report.put("p50Ms", all.percentile(50)).put("p95Ms", all.percentile(95));
        }
        JSON.writerWithDefaultPrettyPrinter().writeValue(directory.resolve("results/metrics.json").toFile(), report);
        assertThat(all.errors).as("failed measured requests").isEmpty();
        assertThat(all.latencies).isNotEmpty();
    }

    private String seedDatabase(String password) throws Exception {
        String url = "jdbc:mysql://127.0.0.1:" + port("MDD_BENCH_MYSQL_PORT") + "/mdd_feed_test?sslMode=REQUIRED";
        String credential = Files.readString(directory.resolve("secrets/app-password")).strip();
        try (var connection = DriverManager.getConnection(url, "mdd", credential);
             var sql = connection.createStatement()) {
            connection.setAutoCommit(false);
            try (var initial = sql.executeQuery("""
                    SELECT (SELECT COUNT(*) FROM mdd_account) + (SELECT COUNT(*) FROM mdd_topic)
                         + (SELECT COUNT(*) FROM mdd_article)""")) {
                initial.next();
                assertThat(initial.getLong(1)).as("benchmark database must be empty").isZero();
            }
            try (var account = connection.prepareStatement("""
                    INSERT INTO mdd_account (id, username, email, password_hash) VALUES (?, ?, ?, ?)""")) {
                String hash = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode(password);
                for (int id = 1; id <= READERS; id++) {
                    account.setInt(1, id);
                    account.setString(2, "reader" + id);
                    account.setString(3, "reader" + id + "@example.test");
                    account.setString(4, hash);
                    account.addBatch();
                }
                account.executeBatch();
            }
            sql.executeUpdate("""
                    INSERT INTO mdd_topic (id, name, description)
                    VALUES (1,'Java','Java'), (2,'SQL','SQL'), (3,'Web','Web')""");
            sql.executeUpdate("""
                    INSERT INTO mdd_subscription (account_id, topic_id)
                    SELECT a.id, t.id FROM mdd_account a CROSS JOIN mdd_topic t WHERE t.id <= 2""");
            sql.execute("SET SESSION cte_max_recursion_depth = 10000");
            int articles = sql.executeUpdate("""
                    INSERT INTO mdd_article (id, topic_id, author_id, title, body, created_at)
                    WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM seq WHERE n<10000)
                    SELECT n, 1+MOD(n-1,3), 1+MOD(n-1,20), CONCAT('Article ',n), REPEAT('x',300),
                           TIMESTAMP('2026-01-01') + INTERVAL n SECOND FROM seq ORDER BY n""");
            assertThat(articles).isEqualTo(10_000);
            connection.commit();
            sql.execute("ANALYZE TABLE mdd_account, mdd_topic, mdd_subscription, mdd_article");
            return connection.getMetaData().getDatabaseProductVersion();
        }
    }

    private HttpClient localClient() throws Exception {
        var store = KeyStore.getInstance(KeyStore.getDefaultType());
        store.load(null, null);
        try (var ca = Files.newInputStream(directory.resolve("ca.crt"))) {
            store.setCertificateEntry("benchmark", CertificateFactory.getInstance("X.509").generateCertificate(ca));
        }
        var trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(store);
        var tls = SSLContext.getInstance("TLS");
        tls.init(null, trust.getTrustManagers(), null);
        return HttpClient.newBuilder().sslContext(tls).version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(TIMEOUT).build();
    }

    private String login(HttpClient client, int id, String password) throws Exception {
        var csrf = client.send(HttpRequest.newBuilder(base.resolve("/api/csrf")).timeout(TIMEOUT).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(csrf.statusCode()).isEqualTo(200);
        String credentials = JSON.writeValueAsString(Map.of("identifier", "reader" + id, "password", password));
        var login = HttpRequest.newBuilder(base.resolve("/api/session")).timeout(TIMEOUT)
                .header("Cookie", cookie(csrf)).header("X-CSRF-TOKEN", JSON.readTree(csrf.body()).required("token").asText())
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(credentials)).build();
        var response = client.send(login, HttpResponse.BodyHandlers.discarding());
        assertThat(response.statusCode()).isEqualTo(204);
        return cookie(response);
    }

    private static String cookie(HttpResponse<?> response) {
        return response.headers().allValues("Set-Cookie").stream().flatMap(header -> HttpCookie.parse(header).stream())
                .filter(cookie -> cookie.getName().equals("SESSION")).findFirst()
                .map(cookie -> "SESSION=" + cookie.getValue()).orElseThrow();
    }

    private void readPage(HttpClient client, String cookie, boolean ascending, Samples samples) throws InterruptedException {
        String order = ascending ? "asc" : "desc";
        var request = HttpRequest.newBuilder(base.resolve("/api/feed?page=0&size=20&order=" + order))
                .timeout(TIMEOUT).header("Cookie", cookie).build();
        long before = System.nanoTime();
        HttpResponse<byte[]> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException failure) {
            samples.error("transport");
            return;
        }
        long latency = System.nanoTime() - before;
        if (response.statusCode() != 200) {
            samples.error("http-" + response.statusCode());
            return;
        }
        try {
            JsonNode page = JSON.readTree(response.body());
            // Only top-level article IDs participate in chronological ordering.
            var items = page.path("items");
            var expected = (ascending ? VISIBLE : VISIBLE.reversed()).subList(0, 20);
            if (page.path("page").asInt(-1) == 0 && page.path("size").asInt(-1) == 20
                    && page.path("hasNext").asBoolean() && items.isArray() && items.size() == 20
                    && IntStream.range(0, 20).allMatch(i -> items.get(i).path("id").asInt(-1) == expected.get(i))) {
                samples.latencies.add(latency);
                return;
            }
        } catch (IOException malformedJson) {
            // Count unreadable JSON with other invalid HTTP 200 responses.
        }
        samples.error("invalid-page");
    }

    private static int port(String variable) {
        int value = Integer.parseInt(System.getenv(variable));
        if (value < 1 || value > 65535) throw new IllegalArgumentException(variable);
        return value;
    }

    private static class Samples {
        final List<Long> latencies = new ArrayList<>();
        final Map<String, Integer> errors = new HashMap<>();

        void error(String type) {
            errors.merge(type, 1, Integer::sum);
        }

        double percentile(int percent) {
            int rank = (int) Math.ceil(latencies.size() * percent / 100.0);
            return latencies.get(rank - 1) / 1e6;
        }
    }
}
