package tn.supcom.tessera.api.error;

import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * A request the runtime cannot read/bind (e.g. a malformed JSON body, which
 * RESTEasy surfaces as a {@link ProcessingException}) becomes a uniform 400
 * (SEC-AU-06) — never a 500, and never the parser's message.
 */
@Provider
public class ProcessingExceptionMapper implements ExceptionMapper<ProcessingException> {

    @Override
    public Response toResponse(ProcessingException exception) {
        return ProblemDetails.response(400);
    }
}
