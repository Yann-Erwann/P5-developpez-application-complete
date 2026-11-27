package com.openclassrooms.mddapi.identity.internal;

import java.io.IOException;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;

final class IdentityRequestBody {
    private static final int MAX_BYTES = 8192;
    private final ObjectReader reader;

    IdentityRequestBody(ObjectMapper json) {
        reader = json.reader()
            .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    JsonNode read(HttpServletRequest request, String... fields) throws IOException {
        return readFields(request, Set.of(fields), fields.length);
    }

    JsonNode readFields(HttpServletRequest request, Set<String> allowed, int minimum) throws IOException {
        if (!isJson(request.getContentType())) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        }
        byte[] body = request.getInputStream().readNBytes(MAX_BYTES + 1);
        if (body.length > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        }
        JsonNode value;
        try {
            value = reader.readTree(body);
        } catch (JsonProcessingException malformed) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (value == null || !value.isObject() || value.size() < minimum) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        for (var field : value.properties()) {
            if (!allowed.contains(field.getKey()) || !field.getValue().isTextual()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
        }
        return value;
    }

    private static boolean isJson(String contentType) {
        try {
            return contentType != null && MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(contentType));
        } catch (InvalidMediaTypeException malformed) {
            return false;
        }
    }
}
