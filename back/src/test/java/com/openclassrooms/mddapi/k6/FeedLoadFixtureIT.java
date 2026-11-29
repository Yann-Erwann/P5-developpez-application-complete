package com.openclassrooms.mddapi.k6;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/** Prépare la base MySQL isolée du banc k6 et enregistre les caractéristiques du jeu de charge. */
class FeedLoadFixtureIT {
    private static final int READERS = 20;
    private final Path directory = Path.of(System.getenv("MDD_BENCH_DIR"));

    /**
     * Alimente une base de banc vide avec vingt lecteurs et dix mille articles, puis écrit les métadonnées du passage.
     *
     * @throws Exception si la lecture des secrets, l’initialisation SQL ou l’écriture du rapport échoue
     */
    @Test
    void preparesReadersAndArticles() throws Exception {
        int mysqlPort = Integer.parseInt(System.getenv("MDD_BENCH_MYSQL_PORT"));
        assertThat(mysqlPort).isBetween(1, 65535);
        String password = Files.readString(directory.resolve("secrets/reader-password")).strip();
        assertThat(password).isNotBlank();
        var database = seedDatabase(mysqlPort, password);
        var metadata = Map.of("mysql", database.version(), "mysqlMaxConnections", database.maxConnections(),
                "java", Runtime.version().toString(), "clients", READERS,
                "articles", 10_000, "availableProcessors", Runtime.getRuntime().availableProcessors());
        new ObjectMapper().writeValue(directory.resolve("fixture.json").toFile(), metadata);
    }

    private DatabaseMetadata seedDatabase(int mysqlPort, String password) throws Exception {
        String url = "jdbc:mysql://127.0.0.1:" + mysqlPort + "/mdd_feed_test?sslMode=REQUIRED";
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
            try (var limits = sql.executeQuery("SELECT @@GLOBAL.max_connections")) {
                limits.next();
                return new DatabaseMetadata(connection.getMetaData().getDatabaseProductVersion(), limits.getInt(1));
            }
        }
    }

    private record DatabaseMetadata(String version, int maxConnections) { }
}
