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

/**
 * Démarre l’API sur un port alloué au test et exerce ses routes via un client HTTP réel.
 * Les réponses métier sont vérifiées contre {@code openapi.yaml}. Chaque scénario suit ses
 * propres comptes et sessions pour les supprimer après exécution.
 */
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

    /** Port du serveur HTTP de ce contexte Spring. */
    @LocalServerPort int port;
    /** Accès à la base de test pour préparer les données et vérifier les effets persistés. */
    @Autowired @NonNull JdbcTemplate jdbc;
    /** Configuration JSON de l’application utilisée pour les requêtes et les assertions. */
    @Autowired ObjectMapper json;
    @Autowired private PasswordEncoder encoder;
    /** Client remplaçable pour simuler la réouverture d’un navigateur avec un cookie conservé. */
    HttpClient client = HttpClient.newHttpClient();

    private final List<Long> accounts = new ArrayList<>();
    private final List<String> sessions = new ArrayList<>();

    /**
     * Membre fictif permettant de comparer les réponses HTTP aux données attendues.
     *
     * @param id identifiant en base
     * @param username nom utilisable à la connexion
     * @param email adresse associée au compte
     * @param password mot de passe en clair réservé au scénario
     */
    record Account(long id, String username, String email, String password) {}

    /**
     * Preuves présentées ensemble lors d’une écriture protégée par CSRF.
     *
     * @param cookie paire nom-valeur à transmettre dans {@code Cookie}
     * @param token jeton à transmettre dans {@code X-CSRF-TOKEN}
     */
    record Session(String cookie, String token) {}

    /**
     * Insère un membre avec des identifiants uniques et le hachage produit par l’application.
     *
     * @return compte enregistré pour le nettoyage de fin de scénario
     */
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

    /**
     * Inclut dans le nettoyage un compte créé par la route d’inscription.
     *
     * @param id identifiant renvoyé à la création du compte
     */
    void trackCreatedAccount(long id) {
        accounts.add(id);
    }

    /**
     * Ajoute un thème dont le nettoyage est à la charge du scénario appelant.
     *
     * @param name nom visible du thème
     * @param description présentation affichée au membre
     * @return identifiant attribué par MySQL
     */
    long insertTopic(String name, String description) {
        return new SimpleJdbcInsert(jdbc).withTableName("mdd_topic").usingColumns("name", "description")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(new MapSqlParameterSource("name", name).addValue("description", description))
                .longValue();
    }

    /**
     * Envoie une requête au serveur du test avec les éléments explicitement fournis.
     *
     * @param method méthode HTTP de l’opération
     * @param path chemin absolu dans l’application, avec sa requête éventuelle
     * @param cookie paire nom-valeur ou {@code null} pour omettre le cookie
     * @param token jeton CSRF ou {@code null} pour omettre l’en-tête
     * @param body texte annoncé comme JSON ou {@code null} pour une requête sans corps
     * @return réponse soumise à la validation du contrat OpenAPI
     * @throws Exception si l’échange HTTP échoue ou est interrompu
     */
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

    /**
     * Envoie une requête préparée, suit les sessions émises et vérifie la réponse OpenAPI.
     *
     * @param request requête destinée au serveur du scénario
     * @return réponse reçue, y compris pour un statut d’erreur prévu par le contrat
     * @throws Exception si le client ne peut pas achever l’échange HTTP
     */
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

    /**
     * Extrait la paire nom-valeur utilisable dans le prochain en-tête {@code Cookie}.
     *
     * @param response réponse portant un en-tête {@code Set-Cookie} avec attributs
     * @return premier cookie sans ses attributs de transport
     */
    String cookie(HttpResponse<String> response) {
        String header = response.headers().firstValue(HttpHeaders.SET_COOKIE).orElseThrow();
        return header.substring(0, header.indexOf(';'));
    }

    /**
     * Demande le jeton courant ou ouvre une session anonyme quand le cookie est omis.
     *
     * @param cookie cookie d’une session en cours, ou {@code null} pour démarrer une session
     * @return couple cookie et jeton permettant une écriture
     * @throws Exception si la lecture HTTP ou le décodage du jeton échoue
     */
    Session csrf(String cookie) throws Exception {
        var response = call("GET", "/api/csrf", cookie, null, null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue(HttpHeaders.CACHE_CONTROL).orElseThrow()).contains("no-store");
        String token = json.readTree(response.body()).required("token").textValue();
        assertThat(token).isNotBlank();
        return new Session(cookie == null ? cookie(response) : cookie, token);
    }

    /**
     * Tente une connexion avec les valeurs fournies pour observer un succès ou un refus.
     *
     * @param cookie cookie à présenter ou {@code null} pour l’omettre
     * @param csrf jeton à présenter ou {@code null} pour l’omettre
     * @param identifier nom ou e-mail soumis
     * @param password mot de passe à vérifier
     * @return réponse de la route de connexion
     * @throws Exception si la construction du JSON ou l’échange HTTP échoue
     */
    HttpResponse<String> login(String cookie, String csrf, String identifier, String password) throws Exception {
        return call("POST", "/api/session", cookie, csrf,
            json.writeValueAsString(Map.of("identifier", identifier, "password", password)));
    }

    /**
     * Ouvre une session anonyme, authentifie le membre et récupère le jeton renouvelé.
     *
     * @param account membre dont les identifiants doivent être valides
     * @return cookie de la session authentifiée et jeton associé
     * @throws Exception si le parcours de connexion ne peut pas être exécuté
     */
    Session authenticate(Account account) throws Exception {
        var anonymous = csrf(null);
        var login = login(anonymous.cookie(), anonymous.token(), account.username(), account.password());
        assertThat(login.statusCode()).isEqualTo(204);
        return csrf(cookie(login));
    }

    /**
     * Contrôle le statut HTTP, le type de média et le statut annoncé dans le problème JSON.
     *
     * @param response réponse d’erreur à examiner
     * @param status statut attendu à la fois dans HTTP et dans le corps
     * @throws Exception si le corps de la réponse ne peut pas être décodé
     */
    void assertProblem(HttpResponse<String> response, int status) throws Exception {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue(HttpHeaders.CONTENT_TYPE).orElseThrow()).startsWith("application/problem+json");
        assertThat(json.readTree(response.body()).required("status").intValue()).isEqualTo(status);
    }

    /** Retire de MySQL les sessions émises et les comptes suivis pendant le scénario. */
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
