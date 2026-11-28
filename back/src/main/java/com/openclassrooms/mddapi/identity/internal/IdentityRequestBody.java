package com.openclassrooms.mddapi.identity.internal;

import java.io.IOException;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openclassrooms.mddapi.http.JsonRequestBody;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class IdentityRequestBody {
    private static final int MAX_BYTES = 8192;
    private final JsonRequestBody reader;

    IdentityRequestBody(ObjectMapper json) {
        reader = new JsonRequestBody(json, MAX_BYTES);
    }

    JsonNode read(HttpServletRequest request, String... fields) throws IOException {
        return readFields(request, Set.of(fields), fields.length);
    }

    JsonNode readFields(HttpServletRequest request, Set<String> allowed, int minimum) throws IOException {
        JsonNode value = reader.readObject(request);
        if (value.size() < minimum) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        for (var field : value.properties()) {
            if (!allowed.contains(field.getKey()) || !field.getValue().isTextual()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
        }
        return value;
    }
}
