package com.openclassrooms.mddapi.identity.internal;

import java.io.IOException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AbstractAuthenticationProcessingFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

final class JsonLoginFilter extends AbstractAuthenticationProcessingFilter {
    private static final int MAX_BODY_BYTES = 8192;
    private final ObjectReader reader;
    private final ApiProblems problems;
    private final LoginAttempts attempts;

    JsonLoginFilter(AuthenticationManager manager, ObjectMapper json, ApiProblems problems, LoginAttempts attempts) {
        super(PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/session"), manager);
        this.reader = json.reader()
            .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        this.problems = problems;
        this.attempts = attempts;
    }

    @Override
    public Authentication attemptAuthentication(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (!isJson(request.getContentType())) {
            problems.write(response, HttpStatus.UNSUPPORTED_MEDIA_TYPE);
            return null;
        }
        byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            problems.write(response, HttpStatus.PAYLOAD_TOO_LARGE);
            return null;
        }
        JsonNode credentials;
        try {
            credentials = reader.readTree(body);
        } catch (JsonProcessingException malformed) {
            problems.write(response, HttpStatus.BAD_REQUEST);
            return null;
        }
        if (credentials == null || credentials.size() != 2
                || !validField(credentials.path("identifier"), 254) || !validField(credentials.path("password"), 1024)) {
            problems.write(response, HttpStatus.BAD_REQUEST);
            return null;
        }
        String identifier = credentials.get("identifier").textValue().strip();
        if (!attempts.allow(request.getRemoteAddr(), identifier)) {
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(LoginAttempts.WINDOW.toSeconds()));
            problems.write(response, HttpStatus.TOO_MANY_REQUESTS);
            return null;
        }
        var token = UsernamePasswordAuthenticationToken.unauthenticated(identifier, credentials.get("password").textValue());
        return getAuthenticationManager().authenticate(token);
    }

    private static boolean validField(JsonNode field, int maximumLength) {
        return field.isTextual() && !field.textValue().isBlank() && field.textValue().length() <= maximumLength;
    }

    private static boolean isJson(String contentType) {
        try {
            return contentType != null && MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(contentType));
        } catch (InvalidMediaTypeException malformed) {
            return false;
        }
    }
}
