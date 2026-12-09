package tn.supcom.tessera.api.error;

import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Catch-all mapper (SEC-AU-06): any unmapped exception becomes a uniform 500
 * "problem+json" with a correlation id. The full stack trace is logged
 * server-side under that correlation id (server logs are not exposed); the client
 * gets nothing but the generic body + id.
 */
@Provider
public class ThrowableMapper implements ExceptionMapper<Throwable> {

    private static final Logger LOG = Logger.getLogger(ThrowableMapper.class.getName());

    @Override
    public Response toResponse(Throwable exception) {
        String correlationId = ProblemDetails.newCorrelationId();
        // Server-side only; no request body/headers/secrets are logged here.
        LOG.log(Level.SEVERE, "unhandled error correlationId={0} type={1}",
                new Object[]{correlationId, exception.getClass().getName()});
        LOG.log(Level.FINE, "stack trace for " + correlationId, exception);
        return ProblemDetails.builder(500, correlationId).build();
    }
}
