package tn.supcom.tessera.api.error;

import jakarta.json.bind.JsonbException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * A malformed JSON request body becomes a uniform 400 (SEC-AU-06), never a 500
 * and never the parser's message (which can reveal the expected structure).
 */
@Provider
public class MalformedJsonMapper implements ExceptionMapper<JsonbException> {

    @Override
    public Response toResponse(JsonbException exception) {
        return ProblemDetails.response(400);
    }
}
