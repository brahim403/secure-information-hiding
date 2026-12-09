package tn.supcom.tessera.api.error;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Maps JAX-RS {@link WebApplicationException} (404/405/406/413/415/400/401/403…)
 * to a uniform RFC 9457 body (SEC-AU-06). A 401 carries
 * {@code WWW-Authenticate: Bearer}. The original reason phrase/body is dropped so
 * no internal detail leaks.
 */
@Provider
public class WebApplicationExceptionMapper implements ExceptionMapper<WebApplicationException> {

    @Override
    public Response toResponse(WebApplicationException exception) {
        int status = exception.getResponse() != null ? exception.getResponse().getStatus() : 500;
        String correlationId = ProblemDetails.newCorrelationId();
        Response.ResponseBuilder builder = ProblemDetails.builder(status, correlationId);
        if (status == 401) {
            builder.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        return builder.build();
    }
}
