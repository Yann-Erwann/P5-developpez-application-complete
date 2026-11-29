package com.openclassrooms.mddapi.identity.internal;

import java.io.IOException;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;

/** Sérialise les erreurs de sécurité en réponses Problem Details dont la mise en cache est interdite. */
final class ApiProblems {
    private final ObjectMapper json;

    /**
     * Réutilise le sérialiseur de l’API.
     * @param json convertisseur de réponses JSON
     */
    ApiProblems(ObjectMapper json) {
        this.json = json;
    }

    /**
     * Écrit un problème JSON générique avec le statut choisi par la couche de sécurité.
     * @param response réponse à renseigner
     * @param status statut HTTP du refus
     * @throws IOException si le corps de réponse ne peut pas être écrit
     */
    void write(HttpServletResponse response, HttpStatus status) throws IOException {
        response.setStatus(status.value());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), ProblemDetail.forStatus(status));
    }
}
