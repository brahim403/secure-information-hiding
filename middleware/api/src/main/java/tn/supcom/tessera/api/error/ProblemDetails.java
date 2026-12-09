package tn.supcom.tessera.api.error;

import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.ws.rs.core.Response;

import java.util.Map;
import java.util.UUID;

/**
 * Builds uniform RFC 9457 {@code application/problem+json} responses (SEC-AU-06).
 * The body never contains stack traces, SQL, internal paths, class names or any
 * hint usable for account enumeration — only a generic title/detail per status
 * and a server-generated correlation id.
 */
public final class ProblemDetails {

    public static final String MEDIA_TYPE = "application/problem+json";

    private record Problem(String title, String detail) {
    }

    // Generic, non-revealing text per status (no specifics, no enumeration).
    private static final Map<Integer, Problem> BY_STATUS = Map.of(
            400, new Problem("Bad Request", "The request could not be processed."),
            401, new Problem("Unauthorized", "Authentication is required."),
            403, new Problem("Forbidden", "Access is denied."),
            404, new Problem("Not Found", "The resource was not found."),
            405, new Problem("Method Not Allowed", "The method is not allowed here."),
            406, new Problem("Not Acceptable", "No acceptable representation is available."),
            413, new Problem("Payload Too Large", "The request payload is too large."),
            415, new Problem("Unsupported Media Type", "The media type is not supported."),
            500, new Problem("Internal Server Error", "An unexpected error occurred."));

    private static final Problem FALLBACK = new Problem("Error", "The request could not be completed.");

    private ProblemDetails() {
    }

    public static String newCorrelationId() {
        return UUID.randomUUID().toString();
    }

    /** Problem body for a status with a server-generated correlation id. */
    public static JsonObject body(int status, String correlationId) {
        Problem p = BY_STATUS.getOrDefault(status, FALLBACK);
        return Json.createObjectBuilder()
                .add("type", "about:blank")
                .add("title", p.title())
                .add("status", status)
                .add("detail", p.detail())
                .add("correlationId", correlationId)
                .build();
    }

    public static Response.ResponseBuilder builder(int status, String correlationId) {
        return Response.status(status).type(MEDIA_TYPE).entity(body(status, correlationId));
    }

    public static Response response(int status) {
        return builder(status, newCorrelationId()).build();
    }
}
