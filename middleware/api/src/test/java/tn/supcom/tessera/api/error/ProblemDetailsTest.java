package tn.supcom.tessera.api.error;

import jakarta.json.JsonObject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** RFC 9457 body hygiene: generic, correlated, no leakage (SEC-AU-06). */
@Tag("SEC-AU-06")
class ProblemDetailsTest {

    @Test
    void body_has_the_required_fields_and_a_correlation_id() {
        JsonObject body = ProblemDetails.body(404, "cid-123");
        assertEquals("about:blank", body.getString("type"));
        assertEquals("Not Found", body.getString("title"));
        assertEquals(404, body.getInt("status"));
        assertEquals("cid-123", body.getString("correlationId"));
        assertTrue(body.containsKey("detail"));
    }

    @Test
    void body_never_leaks_internal_detail() {
        String json = ProblemDetails.body(500, "cid").toString();
        for (String leak : new String[]{
                "Exception", "java.", "Caused by", "\tat ", "SELECT ", "INSERT ",
                "/home/", "C:\\", ".java", "tn.supcom", "NullPointer", "SQL"}) {
            assertFalse(json.contains(leak), "problem+json must not contain: " + leak);
        }
    }

    @Test
    void detail_is_uniform_so_it_cannot_enumerate() {
        // 401 (auth required) must read identically whatever the real cause.
        assertEquals(ProblemDetails.body(401, "a").getString("detail"),
                ProblemDetails.body(401, "b").getString("detail"));
    }

    @Test
    void correlation_ids_are_unique() {
        assertNotEquals(ProblemDetails.newCorrelationId(), ProblemDetails.newCorrelationId());
    }

    @Test
    void unknown_status_falls_back_without_leaking() {
        JsonObject body = ProblemDetails.body(418, "cid");
        assertEquals(418, body.getInt("status"));
        assertTrue(body.containsKey("title"));
        assertFalse(body.toString().contains("tn.supcom"));
    }
}
