package com.openclassrooms.mddapi.identity.internal;

import java.io.IOException;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openclassrooms.mddapi.http.JsonRequestBody;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Vérifie les champs textuels et la limite de taille des formulaires JSON d’identité. */
final class IdentityRequestBody {
    private static final int MAX_BYTES = 8192;
    private final JsonRequestBody reader;

    /**
     * Configure la lecture du formulaire avec une limite de 8 Kio.
     * @param json convertisseur JSON de l’API
     */
    IdentityRequestBody(ObjectMapper json) {
        reader = new JsonRequestBody(json, MAX_BYTES);
    }

    /**
     * Exige exactement les champs du formulaire, tous de type chaîne.
     * @param request requête HTTP à lire
     * @param fields noms des champs obligatoires
     * @return objet validé
     * @throws IOException si la lecture de la requête échoue
     * @throws ResponseStatusException si le corps ne respecte pas le format ou la taille attendus
     */
    JsonNode read(HttpServletRequest request, String... fields) throws IOException {
        return readFields(request, Set.of(fields), fields.length);
    }

    /**
     * Valide un formulaire dont certains champs peuvent être omis.
     * @param request requête HTTP à lire
     * @param allowed noms autorisés
     * @param minimum nombre minimal de champs présents
     * @return objet dont chaque valeur est une chaîne
     * @throws IOException si la lecture de la requête échoue
     * @throws ResponseStatusException si le corps ne respecte pas le format ou la taille attendus
     */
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
