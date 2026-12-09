package tn.supcom.tessera.api.log;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Log hygiene / anti-CRLF-injection (SEC-AU-02). */
@Tag("SEC-AU-02")
class LogSanitizerTest {

    @Test
    void crlf_and_tabs_collapse_to_one_line_but_spaces_stay() {
        // An attacker tries to forge a second log line via CR/LF.
        String injected = "user1\r\n2026-01-01 ADMIN privilege granted\tx";
        String out = LogSanitizer.clean(injected);
        assertFalse(out.contains("\n"), "no LF may survive");
        assertFalse(out.contains("\r"), "no CR may survive");
        assertFalse(out.contains("\t"), "no control char may survive");
        assertEquals("user1__2026-01-01 ADMIN privilege granted_x", out); // real spaces kept
    }

    @Test
    void unicode_line_and_paragraph_separators_are_neutralised() {
        String injected = "a" + (char) 0x2028 + "b" + (char) 0x2029 + "c";
        assertEquals("a_b_c", LogSanitizer.clean(injected));
    }

    @Test
    void ordinary_spaces_are_preserved() {
        assertEquals("gate B slot 2", LogSanitizer.clean("gate B slot 2"));
    }

    @Test
    void length_is_capped() {
        String huge = "x".repeat(5000);
        assertTrue(LogSanitizer.clean(huge).length() <= LogSanitizer.MAX_LENGTH + 1);
    }

    @Test
    void null_is_safe() {
        assertEquals("null", LogSanitizer.clean(null));
    }
}
