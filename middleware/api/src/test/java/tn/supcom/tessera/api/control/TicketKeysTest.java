package tn.supcom.tessera.api.control;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tn.supcom.tessera.api.domain.AdmissionResult;
import tn.supcom.tessera.api.domain.Assignment;
import tn.supcom.tessera.api.domain.Event;
import tn.supcom.tessera.api.domain.Ticket;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The ticket signing key is loaded from a PKCS#12 key store, never generated, so
 * tickets keep verifying across restarts (issue #6). Key stores are created with
 * the JDK's own keytool, exactly as an operator would.
 */
class TicketKeysTest {

    private static final String PASSWORD = "test-store-pass-6";

    @TempDir
    Path dir;

    private TicketRepository tickets;
    private AssignmentRepository assignments;
    private EventRepository events;

    @BeforeEach
    void setUp() {
        tickets = new TicketRepository();
        assignments = new AssignmentRepository();
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));
        events = new EventRepository();
        events.save(new Event("evt-42", Map.of("slot-1", new Event.Slot(
                Instant.parse("2026-06-01T17:00:00Z"), Instant.parse("2026-06-01T23:00:00Z")))));
    }

    // ------------------------------------------------------------------ persistence and rotation

    @Test
    void ticket_issued_before_a_restart_is_admitted_after_it() throws Exception {
        Path store = keyStore("tessera-ticket-2026a");
        Ticket ticket = issue(TicketKeys.fromKeyStore(store, PASSWORD.toCharArray(), "tessera-ticket-2026a"));

        // "Restart": a brand-new TicketKeys loaded from the same file.
        TicketKeys afterRestart = TicketKeys.fromKeyStore(store, PASSWORD.toCharArray(), "tessera-ticket-2026a");

        assertEquals(AdmissionResult.ADMITTED, scanWith(afterRestart, ticket));
    }

    @Test
    void the_key_id_is_the_key_store_alias() throws Exception {
        Path store = keyStore("tessera-ticket-2026a");
        TicketKeys keys = TicketKeys.fromKeyStore(store, PASSWORD.toCharArray(), "tessera-ticket-2026a");

        assertEquals("tessera-ticket-2026a", keys.kid());
        assertEquals("tessera-ticket-2026a", issue(keys).claims().kid());
    }

    @Test
    void old_tickets_still_verify_after_a_rotation() throws Exception {
        Path store = keyStore("tessera-ticket-2026a", "tessera-ticket-2026b");
        Ticket oldTicket = issue(TicketKeys.fromKeyStore(store, PASSWORD.toCharArray(), "tessera-ticket-2026a"));

        TicketKeys rotated = TicketKeys.fromKeyStore(store, PASSWORD.toCharArray(), "tessera-ticket-2026b");
        Ticket newTicket = issue(rotated);

        assertEquals("tessera-ticket-2026b", newTicket.claims().kid(), "new tickets use the new key");
        assertEquals(AdmissionResult.ADMITTED, scanWith(rotated, oldTicket), "old tickets keep verifying");
        assertEquals(AdmissionResult.ADMITTED, scanWith(rotated, newTicket));
    }

    @Test
    void ticket_signed_by_a_key_outside_the_store_is_invalid() throws Exception {
        Ticket foreign = issue(TicketKeys.fromKeyStore(keyStore("other-store-key"), PASSWORD.toCharArray(), "other-store-key"));
        Path store = keyStore("tessera-ticket-2026a");
        TicketKeys ours = TicketKeys.fromKeyStore(store, PASSWORD.toCharArray(), "tessera-ticket-2026a");

        assertEquals(AdmissionResult.INVALID_SIGNATURE, scanWith(ours, foreign));
    }

    @Test
    void two_temporary_test_key_sets_never_share_a_key_id() {
        assertFalse(TicketKeys.ephemeral().kid().equals(TicketKeys.ephemeral().kid()));
    }

    // ------------------------------------------------------------------ fail-closed loading

    @Test
    void missing_configuration_refuses_to_load() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> TicketKeys.fromConfiguration(name -> null));
        assertTrue(e.getMessage().contains(TicketKeys.KEYSTORE_PATH), "the message says what to configure");
    }

    @Test
    void configuration_is_read_from_the_three_settings() throws Exception {
        Path store = keyStore("tessera-ticket-2026a");
        Map<String, String> settings = Map.of(
                TicketKeys.KEYSTORE_PATH, store.toString(),
                TicketKeys.KEYSTORE_PASSWORD, PASSWORD,
                TicketKeys.CURRENT_KEY, "tessera-ticket-2026a");

        assertEquals("tessera-ticket-2026a", TicketKeys.fromConfiguration(settings::get).kid());
    }

    @Test
    void missing_key_store_file_refuses_to_load() {
        assertThrows(IllegalStateException.class,
                () -> TicketKeys.fromKeyStore(dir.resolve("absent.p12"), PASSWORD.toCharArray(), "k"));
    }

    @Test
    void wrong_password_refuses_to_load_without_revealing_it() throws Exception {
        Path store = keyStore("tessera-ticket-2026a");
        String wrong = "wrong-pass-123";

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> TicketKeys.fromKeyStore(store, wrong.toCharArray(), "tessera-ticket-2026a"));
        for (Throwable t = e; t != null; t = t.getCause()) {
            assertFalse(String.valueOf(t.getMessage()).contains(wrong), "the password must never appear in errors");
            assertFalse(String.valueOf(t.getMessage()).contains(PASSWORD));
        }
    }

    @Test
    void unknown_current_key_refuses_to_load() throws Exception {
        Path store = keyStore("tessera-ticket-2026a");

        assertThrows(IllegalStateException.class,
                () -> TicketKeys.fromKeyStore(store, PASSWORD.toCharArray(), "tessera-ticket-2099"));
    }

    @Test
    void current_key_that_is_not_ed25519_refuses_to_load() throws Exception {
        Path store = dir.resolve("mixed.p12");
        keytool("-genkeypair", "-alias", "rsa-key", "-keyalg", "RSA", "-keysize", "2048", "-dname", "CN=Tessera test",
                "-validity", "1", "-storetype", "PKCS12", "-keystore", store.toString(),
                "-storepass", PASSWORD, "-noprompt");

        assertThrows(IllegalStateException.class,
                () -> TicketKeys.fromKeyStore(store, PASSWORD.toCharArray(), "rsa-key"));
    }

    // ------------------------------------------------------------------ helpers

    private Ticket issue(TicketKeys keys) {
        return new IssuanceService(tickets, keys).issue("organizer-1", "buyer-1", "evt-42", "GATE-B", "A-12", "slot-1");
    }

    private AdmissionResult scanWith(TicketKeys keys, Ticket ticket) {
        Clock duringSlot = Clock.fixed(Instant.parse("2026-06-01T18:00:00Z"), ZoneOffset.UTC);
        return new ScanService(tickets, assignments, events, keys, duringSlot).scan("agent-1", ticket.id());
    }

    /** A new key store in the temp dir, with one Ed25519 key per alias. */
    private Path keyStore(String... aliases) throws Exception {
        Path store = Files.createTempFile(dir, "ticket-keys", ".p12");
        Files.delete(store); // keytool creates it
        for (String alias : aliases) {
            keytool("-genkeypair", "-alias", alias, "-keyalg", "Ed25519", "-dname", "CN=Tessera test",
                    "-validity", "1", "-storetype", "PKCS12", "-keystore", store.toString(),
                    "-storepass", PASSWORD, "-noprompt");
        }
        return store;
    }

    private static void keytool(String... args) throws Exception {
        String exe = System.getProperty("os.name").toLowerCase().contains("win") ? "keytool.exe" : "keytool";
        List<String> command = new java.util.ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", exe).toString());
        command.addAll(List.of(args));
        Process p = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertTrue(p.waitFor(30, TimeUnit.SECONDS), "keytool timed out");
        assertEquals(0, p.exitValue(), "keytool failed: " + String.join(" ", args));
    }
}
