package com.openclassrooms.mddapi.http;

import java.io.IOException;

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

/** Lecture bornée des objets JSON reçus par les contrôleurs et les filtres HTTP. */
public final class JsonRequestBody {
    private final ObjectReader reader;
    private final int maxBytes;

    /**
     * Prépare un lecteur qui refuse les clés dupliquées et les valeurs après l’objet.
     * @param json configuration Jackson de l'application
     * @param maxBytes taille maximale du corps acceptée, en octets
     */
    public JsonRequestBody(ObjectMapper json, int maxBytes) {
        this.maxBytes = maxBytes;
        reader = json.reader().with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    /**
     * Consomme le flux HTTP une fois et exige un objet JSON à sa racine.
     * @param request requête dont le corps reste à lire
     * @return objet à valider selon les règles du parcours appelant
     * @throws IOException si la lecture du flux échoue
     * @throws ResponseStatusException pour un média incompatible (415), un corps trop grand
     *         (413) ou un contenu JSON invalide (400)
     */
    public JsonNode readObject(HttpServletRequest request) throws IOException {
        try {
            String contentType = request.getContentType();
            if (contentType == null || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(contentType))) {
                throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
            }
        } catch (InvalidMediaTypeException malformed) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        }
        byte[] bytes = request.getInputStream().readNBytes(maxBytes + 1);
        if (bytes.length > maxBytes) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        }
        try {
            JsonNode value = reader.readTree(bytes);
            if (value != null && value.isObject()) {
                return value;
            }
        } catch (JsonProcessingException malformed) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
}
