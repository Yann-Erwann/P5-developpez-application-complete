package com.openclassrooms.mddapi.api;

import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.model.SimpleResponse;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import com.atlassian.oai.validator.schema.SchemaValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.lang.NonNull;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@TestPropertySource("classpath:/application-test.properties")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class SessionHttpFixture {
    private static final OpenApiInteractionValidator CONTRACT = OpenApiInteractionValidator
            .createForSpecificationUrl(Path.of("openapi.yaml").toUri().toString())
            .withStrictOperationPathMatching()
            // OpenAPI permits extra properties unless the schema explicitly closes the object.
            .withLevelResolver(LevelResolver.create()
                    .withLevel(SchemaValidator.ADDITIONAL_PROPERTIES_KEY, ValidationReport.Level.IGNORE)
                    .build())
            .build();

    @LocalServerPort int port;
    @Autowired @NonNull JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired private PasswordEncoder encoder;
    HttpClient client = HttpClient.newHttpClient();

    private final List<Long> accounts = new ArrayList<>();
    private final List<String> sessions = new ArrayList<>();

    record Account(long id, String username, String email, String password) {}
    record Session(String cookie, String token) {}

    Account account() {
        String username = "test-" + UUID.randomUUID();
        String email = username + "@example.org";
        String password = UUID.randomUUID() + "aA!";
        long id = new SimpleJdbcInsert(jdbc).withTableName("mdd_account").usingColumns("username", "email", "password_hash")
            .usingGeneratedKeyColumns("id")
            .executeAndReturnKey(new MapSqlParameterSource("username", username).addValue("email", email)
                    .addValue("password_hash", encoder.encode(password)))
            .longValue();
        accounts.add(id);
        return new Account(id, username, email, password);
    }

    void trackCreatedAccount(long id) {
        accounts.add(id);
    }

    long insertTopic(String name, String description) {
        return new SimpleJdbcInsert(jdbc).withTableName("mdd_topic").usingColumns("name", "description")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(new MapSqlParameterSource("name", name).addValue("description", description))
                .longValue();
    }

    HttpResponse<String> call(String method, String path, String cookie, String token, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
            .timeout(Duration.ofSeconds(15));
        if (cookie != null) {
            request.header(HttpHeaders.COOKIE, cookie);
        }
        if (token != null) {
            request.header("X-CSRF-TOKEN", token);
        }
        if (body != null) {
            request.header(HttpHeaders.CONTENT_TYPE, "application/json");
        }
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return send(request.build());
    }

    HttpResponse<String> send(HttpRequest request) throws Exception {
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        for (String header : response.headers().allValues(HttpHeaders.SET_COOKIE)) {
            var issued = HttpCookie.parse(header).getFirst();
            if ("SESSION".equals(issued.getName()) && !issued.getValue().isEmpty()) {
                sessions.add(new String(Base64.getDecoder().decode(issued.getValue()), StandardCharsets.US_ASCII));
            }
        }
        var actual = SimpleResponse.Builder.status(response.statusCode());
        response.headers().map().forEach(actual::withHeader);
        if (!response.body().isEmpty()) {
            actual.withBody(response.body());
        }
        String path = request.uri().getPath();
        var report = CONTRACT.validateResponse(path, Request.Method.valueOf(request.method()), actual.build());
        assertThat(report.getMessages())
                .as("OpenAPI %s %s → %d", request.method(), path, response.statusCode())
                .filteredOn(message -> message.getLevel() == ValidationReport.Level.ERROR)
                .extracting(ValidationReport.Message::getKey)
                .isEmpty();
        return response;
    }

    String cookie(HttpResponse<String> response) {
        String header = response.headers().firstValue(HttpHeaders.SET_COOKIE).orElseThrow();
        return header.substring(0, header.indexOf(';'));
    }

    Session csrf(String cookie) throws Exception {
        var response = call("GET", "/api/csrf", cookie, null, null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue(HttpHeaders.CACHE_CONTROL).orElseThrow()).contains("no-store");
        String token = json.readTree(response.body()).required("token").textValue();
        assertThat(token).isNotBlank();
        return new Session(cookie == null ? cookie(response) : cookie, token);
    }

    HttpResponse<String> login(String cookie, String csrf, String identifier, String password) throws Exception {
        return call("POST", "/api/session", cookie, csrf,
            json.writeValueAsString(Map.of("identifier", identifier, "password", password)));
    }

    Session authenticate(Account account) throws Exception {
        var anonymous = csrf(null);
        var login = login(anonymous.cookie(), anonymous.token(), account.username(), account.password());
        assertThat(login.statusCode()).isEqualTo(204);
        return csrf(cookie(login));
    }

    void assertProblem(HttpResponse<String> response, int status) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue(HttpHeaders.CONTENT_TYPE).orElseThrow()).startsWith("application/problem+json");
        assertThat(json.readTree(response.body()).required("status").intValue()).isEqualTo(status);
    }

    @AfterEach
    void removeOwnedSessionsAndAccounts() {
        for (String session : sessions) {
            jdbc.update("DELETE FROM SPRING_SESSION WHERE SESSION_ID = ?", session);
        }
        for (long account : accounts) {
            jdbc.update("DELETE FROM mdd_account WHERE id = ?", account);
        }
    }
}
