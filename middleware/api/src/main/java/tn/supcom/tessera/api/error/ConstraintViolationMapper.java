package tn.supcom.tessera.api.error;

import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Bean Validation failures become a uniform 400 (SEC-AU-06). The violated field
 * names are deliberately NOT echoed, so the error cannot be used to probe the
 * model or enumerate accepted values.
 */
@Provider
public class ConstraintViolationMapper implements ExceptionMapper<ConstraintViolationException> {

    @Override
    public Response toResponse(ConstraintViolationException exception) {
        return ProblemDetails.response(400);
    }
}
