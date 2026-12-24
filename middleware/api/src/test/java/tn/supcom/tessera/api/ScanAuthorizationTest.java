package tn.supcom.tessera.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tn.supcom.tessera.api.control.AssignmentRepository;
import tn.supcom.tessera.api.control.EventRepository;
import tn.supcom.tessera.api.control.IssuanceService;
import tn.supcom.tessera.api.control.ScanService;
import tn.supcom.tessera.api.control.TicketKeys;
import tn.supcom.tessera.api.control.TicketRepository;
import tn.supcom.tessera.api.domain.AdmissionResult;
import tn.supcom.tessera.api.domain.AdmissionResult.Alert;
import tn.supcom.tessera.api.domain.Assignment;
import tn.supcom.tessera.api.domain.Event;
import tn.supcom.tessera.api.domain.Ticket;
import tn.supcom.tessera.api.domain.TicketStatus;
import tn.supcom.tessera.proof.TicketClaims;

import java.text.MessageFormat;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le scan doit comparer le billet avec l'affectation de l'agent (issue #3). */
class ScanAuthorizationTest {

    /** Créneau « slot-1 » des événements de test : 17:00 (inclus) à 23:00 (exclu). */
    private static final Event.Slot SLOT_1 = new Event.Slot(
            Instant.parse("2026-06-01T17:00:00Z"), Instant.parse("2026-06-01T23:00:00Z"));
    /** Heure fixe des scans, pendant le créneau. */
    private static final Instant NOW = Instant.parse("2026-06-01T18:00:00Z");

    private TicketRepository tickets;
    private AssignmentRepository assignments;
    private EventRepository events;
    private TicketKeys keys;
    private IssuanceService issuance;
    private ScanService scan;

    @BeforeEach
    void setUp() {
        tickets = new TicketRepository();
        assignments = new AssignmentRepository();
        events = new EventRepository();
        events.save(new Event("evt-42", Map.of("slot-1", SLOT_1)));
        events.save(new Event("evt-99", Map.of("slot-1", SLOT_1)));
        keys = TicketKeys.ephemeral();
        issuance = new IssuanceService(tickets, keys);
        scan = scanAt(NOW);
    }

    /** Le même service de scan, mais avec une horloge fixée à {@code time}. */
    private ScanService scanAt(Instant time) {
        return new ScanService(tickets, assignments, events, keys, Clock.fixed(time, ZoneOffset.UTC));
    }

    /** Copie du billet avec des claims modifiés, en gardant la signature d'origine. */
    private Ticket withClaims(Ticket original, String id, TicketClaims claims) {
        Ticket copy = new Ticket(id, original.ownerId(), original.issuedBy(), original.kid(), claims,
                original.signature());
        tickets.save(copy);
        return copy;
    }

    /** Billet standard : evt-42, porte GATE-B. */
    private Ticket ticketForEvt42GateB() {
        return issuance.issue("organizer-1", "buyer-1", "evt-42", "GATE-B", "A-12", "slot-1");
    }

    // ------------------------------------------------------------------ cas nominal

    @Test
    void right_event_and_gate_is_admitted_and_consumes_the_ticket() {
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        AdmissionResult result = scan.scan("agent-1", ticket.id());

        assertEquals(AdmissionResult.ADMITTED, result);
        assertEquals(TicketStatus.CONSUMED, ticket.status());
    }

    // ------------------------------------------------------------------ mauvaise affectation

    @Test
    void ticket_for_another_event_is_refused() {
        // Préparer : un billet pour evt-42, un agent qui travaille à evt-99
        Ticket ticket = issuance.issue("organizer-1", "buyer-1", "evt-42", "GATE-B", "A-12", "slot-1");
        assignments.assign("agent-1", new Assignment("evt-99", "GATE-B"));

        // Agir : l'agent scanne le billet
        AdmissionResult result = scan.scan("agent-1", ticket.id());

        // Vérifier : refusé pour le bon motif, et le billet n'est pas consommé
        assertEquals(AdmissionResult.WRONG_EVENT, result);
        assertEquals(TicketStatus.ISSUED, ticket.status(), "un refus ne doit pas consommer le billet");
    }

    @Test
    void ticket_for_another_gate_is_refused_without_consuming() {
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-A"));

        assertEquals(AdmissionResult.WRONG_GATE, scan.scan("agent-1", ticket.id()));
        assertEquals(TicketStatus.ISSUED, ticket.status(), "un refus ne doit pas consommer le billet");
    }

    @Test
    void agent_without_assignment_is_refused_without_consuming() {
        Ticket ticket = ticketForEvt42GateB();

        assertEquals(AdmissionResult.NOT_ASSIGNED, scan.scan("agent-1", ticket.id()));
        assertEquals(TicketStatus.ISSUED, ticket.status());
    }

    @Test
    void unassigned_agent_gets_not_assigned_even_for_unknown_ticket() {
        // Un agent non affecté n'apprend rien sur les billets (le billet n'est même pas cherché).
        assertEquals(AdmissionResult.NOT_ASSIGNED, scan.scan("agent-1", "does-not-exist"));
    }

    @Test
    void refused_at_wrong_gate_then_admitted_at_right_gate() {
        // Un refus ne « brûle » pas le billet : le détenteur passe à la bonne porte.
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-a", new Assignment("evt-42", "GATE-A"));
        assignments.assign("agent-b", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.WRONG_GATE, scan.scan("agent-a", ticket.id()));
        assertEquals(AdmissionResult.ADMITTED, scan.scan("agent-b", ticket.id()));
    }

    @Test
    void reassignment_takes_effect_immediately() {
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-1", new Assignment("evt-99", "GATE-B"));
        assertEquals(AdmissionResult.WRONG_EVENT, scan.scan("agent-1", ticket.id()));

        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));
        assertEquals(AdmissionResult.ADMITTED, scan.scan("agent-1", ticket.id()));
    }

    @Test
    void unassigned_agent_can_no_longer_scan() {
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));
        assignments.unassign("agent-1");

        assertEquals(AdmissionResult.NOT_ASSIGNED, scan.scan("agent-1", ticket.id()));
        assertEquals(TicketStatus.ISSUED, ticket.status());
    }

    // ------------------------------------------------------------------ billet déjà utilisé / inconnu

    @Test
    void second_scan_reports_already_used() {
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        scan.scan("agent-1", ticket.id());
        assertEquals(AdmissionResult.ALREADY_USED, scan.scan("agent-1", ticket.id()));
    }

    @Test
    void used_ticket_is_flagged_as_already_used_even_at_wrong_gate() {
        // Une copie présentée à une autre porte du même événement doit déclencher l'alerte fraude,
        // pas une simple redirection.
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-b", new Assignment("evt-42", "GATE-B"));
        assignments.assign("agent-a", new Assignment("evt-42", "GATE-A"));
        scan.scan("agent-b", ticket.id());

        assertEquals(AdmissionResult.ALREADY_USED, scan.scan("agent-a", ticket.id()));
    }

    @Test
    void used_ticket_at_another_event_is_still_wrong_event() {
        // Un agent d'un autre événement n'apprend pas si le billet a été utilisé.
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));
        assignments.assign("agent-9", new Assignment("evt-99", "GATE-B"));
        scan.scan("agent-1", ticket.id());

        assertEquals(AdmissionResult.WRONG_EVENT, scan.scan("agent-9", ticket.id()));
    }

    @Test
    void unknown_ticket_is_denied() {
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.DENIED, scan.scan("agent-1", "does-not-exist"));
    }

    @Test
    void null_inputs_are_refused_without_exception() {
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.DENIED, scan.scan("agent-1", null));
        assertEquals(AdmissionResult.NOT_ASSIGNED, scan.scan(null, ticketForEvt42GateB().id()));
    }

    @Test
    void assignment_requires_event_and_gate() {
        assertThrows(IllegalArgumentException.class, () -> new Assignment("evt-42", " "));
        assertThrows(IllegalArgumentException.class, () -> new Assignment(null, "GATE-B"));
    }

    // ------------------------------------------------------------------ créneau

    @Test
    void scan_before_the_slot_is_refused_without_consuming() {
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.OUTSIDE_SLOT, scanAt(SLOT_1.start().minusSeconds(1)).scan("agent-1", ticket.id()));
        assertEquals(TicketStatus.ISSUED, ticket.status(), "un refus ne doit pas consommer le billet");
    }

    @Test
    void scan_at_the_first_second_of_the_slot_is_admitted() {
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.ADMITTED, scanAt(SLOT_1.start()).scan("agent-1", ticket.id()));
    }

    @Test
    void scan_at_the_end_of_the_slot_is_refused() {
        // La fin est exclue : à 23:00:00 pile, le créneau est fermé.
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.OUTSIDE_SLOT, scanAt(SLOT_1.end()).scan("agent-1", ticket.id()));
    }

    @Test
    void refused_before_the_slot_then_admitted_during_it() {
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.OUTSIDE_SLOT, scanAt(SLOT_1.start().minusSeconds(60)).scan("agent-1", ticket.id()));
        assertEquals(AdmissionResult.ADMITTED, scan.scan("agent-1", ticket.id()));
    }

    @Test
    void slot_unknown_to_the_event_is_refused() {
        Ticket ticket = issuance.issue("organizer-1", "buyer-1", "evt-42", "GATE-B", "A-12", "slot-9");
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.OUTSIDE_SLOT, scan.scan("agent-1", ticket.id()));
        assertEquals(TicketStatus.ISSUED, ticket.status());
    }

    @Test
    void event_without_a_schedule_is_refused() {
        // Fail-closed : sans créneau connu, on ne peut pas dire que le billet est valide maintenant.
        Ticket ticket = issuance.issue("organizer-1", "buyer-1", "evt-77", "GATE-B", "A-12", "slot-1");
        assignments.assign("agent-1", new Assignment("evt-77", "GATE-B"));

        assertEquals(AdmissionResult.OUTSIDE_SLOT, scan.scan("agent-1", ticket.id()));
    }

    @Test
    void outside_the_slot_wins_over_wrong_gate() {
        // Inutile de rediriger vers une autre porte si le billet n'est pas valide à cette heure.
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-a", new Assignment("evt-42", "GATE-A"));

        assertEquals(AdmissionResult.OUTSIDE_SLOT, scanAt(SLOT_1.end()).scan("agent-a", ticket.id()));
    }

    @Test
    void slot_needs_a_start_before_its_end() {
        Instant t = Instant.parse("2026-06-01T17:00:00Z");
        assertThrows(IllegalArgumentException.class, () -> new Event.Slot(t, t));
        assertThrows(IllegalArgumentException.class, () -> new Event.Slot(t, null));
    }

    // ------------------------------------------------------------------ signature

    @Test
    void claims_modified_after_signing_are_refused_without_consuming() {
        Ticket ticket = ticketForEvt42GateB();
        TicketClaims c = ticket.claims();
        Ticket forged = withClaims(ticket, ticket.id(),
                new TicketClaims(c.ticketId(), c.eventId(), c.gate(), "VIP-1", c.slot(), c.formatVersion(), c.kid()));
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.INVALID_SIGNATURE, scan.scan("agent-1", forged.id()));
        assertEquals(TicketStatus.ISSUED, forged.status(), "un billet falsifié ne doit pas être consommé");
    }

    @Test
    void signature_is_checked_before_the_event() {
        // Le faussaire réécrit l'événement pour qu'il corresponde à l'agent : refusé quand même.
        Ticket ticket = ticketForEvt42GateB();
        TicketClaims c = ticket.claims();
        Ticket forged = withClaims(ticket, ticket.id(),
                new TicketClaims(c.ticketId(), "evt-99", c.gate(), c.seat(), c.slot(), c.formatVersion(), c.kid()));
        assignments.assign("agent-9", new Assignment("evt-99", "GATE-B"));

        assertEquals(AdmissionResult.INVALID_SIGNATURE, scan.scan("agent-9", forged.id()));
    }

    @Test
    void ticket_signed_with_another_key_is_refused() {
        IssuanceService rogue = new IssuanceService(tickets, TicketKeys.ephemeral());
        Ticket ticket = rogue.issue("organizer-1", "buyer-1", "evt-42", "GATE-B", "A-12", "slot-1");
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.INVALID_SIGNATURE, scan.scan("agent-1", ticket.id()));
    }

    @Test
    void signed_claims_copied_under_another_id_are_refused() {
        // Claims et signature valides, mais rangés sous un autre identifiant.
        Ticket ticket = ticketForEvt42GateB();
        Ticket copy = withClaims(ticket, "copied-id", ticket.claims());
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.INVALID_SIGNATURE, scan.scan("agent-1", copy.id()));
    }

    @Test
    void genuine_ticket_still_verifies() {
        Ticket ticket = ticketForEvt42GateB();
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.ADMITTED, scan.scan("agent-1", ticket.id()));
    }

    // ------------------------------------------------------------------ messages d'alerte

    @Nested
    class AlertMessages {

        @ParameterizedTest
        @EnumSource(AdmissionResult.class)
        void every_result_has_an_alert_and_a_message(AdmissionResult result) {
            assertTrue(result.alert() != null);
            assertFalse(result.message().isBlank(), result + " needs a message for the agent");
        }

        @ParameterizedTest
        @EnumSource(AdmissionResult.class)
        void only_admitted_lets_the_holder_in(AdmissionResult result) {
            assertEquals(result == AdmissionResult.ADMITTED, result.admitted());
            assertEquals(result == AdmissionResult.ADMITTED, result.alert() == Alert.NONE,
                    "only an admission may carry no alert");
        }

        @Test
        void replay_is_the_critical_alert() {
            assertEquals(Alert.CRITICAL, AdmissionResult.ALREADY_USED.alert());
            assertTrue(AdmissionResult.ALREADY_USED.message().contains("supervisor"));
        }

        @Test
        void forgery_is_a_critical_alert() {
            assertEquals(Alert.CRITICAL, AdmissionResult.INVALID_SIGNATURE.alert());
            assertTrue(AdmissionResult.INVALID_SIGNATURE.message().contains("supervisor"));
        }

        @Test
        void refusals_that_keep_the_ticket_say_so() {
            for (AdmissionResult r : List.of(AdmissionResult.WRONG_GATE, AdmissionResult.WRONG_EVENT,
                    AdmissionResult.NOT_ASSIGNED, AdmissionResult.OUTSIDE_SLOT)) {
                assertTrue(r.message().contains("not used"), r + " must tell the agent the ticket is still valid");
            }
        }
    }

    // ------------------------------------------------------------------ journal d'audit

    @Nested
    class AuditLog {

        private final Logger logger = Logger.getLogger(ScanService.class.getName());
        private final List<LogRecord> records = new ArrayList<>();
        private final Handler capture = new Handler() {
            @Override
            public void publish(LogRecord r) {
                records.add(r);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        private Level previousLevel;

        @BeforeEach
        void attach() {
            previousLevel = logger.getLevel();
            logger.setLevel(Level.ALL);
            logger.addHandler(capture);
        }

        @AfterEach
        void detach() {
            logger.removeHandler(capture);
            logger.setLevel(previousLevel);
        }

        private String text(LogRecord r) {
            return MessageFormat.format(r.getMessage(), r.getParameters());
        }

        @Test
        void replay_is_logged_as_severe_without_the_ticket_id() {
            Ticket ticket = ticketForEvt42GateB();
            assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));
            scan.scan("agent-1", ticket.id());
            records.clear();

            scan.scan("agent-1", ticket.id());

            assertEquals(1, records.size());
            LogRecord r = records.get(0);
            assertEquals(Level.SEVERE, r.getLevel());
            assertTrue(text(r).contains("decision=ALREADY_USED"));
            assertTrue(text(r).contains("agent=agent-1"));
            assertFalse(text(r).contains(ticket.id()), "the ticket id is a bearer secret and must not be logged");
        }

        @Test
        void forgery_is_logged_as_severe_without_the_ticket_id() {
            Ticket ticket = ticketForEvt42GateB();
            TicketClaims c = ticket.claims();
            Ticket forged = withClaims(ticket, ticket.id(),
                    new TicketClaims(c.ticketId(), c.eventId(), c.gate(), "VIP-1", c.slot(), c.formatVersion(), c.kid()));
            assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

            scan.scan("agent-1", forged.id());

            assertEquals(1, records.size());
            assertEquals(Level.SEVERE, records.get(0).getLevel());
            assertTrue(text(records.get(0)).contains("decision=INVALID_SIGNATURE"));
            assertFalse(text(records.get(0)).contains(forged.id()));
        }

        @Test
        void wrong_gate_is_info_and_wrong_event_is_warning() {
            Ticket ticket = ticketForEvt42GateB();
            assignments.assign("agent-a", new Assignment("evt-42", "GATE-A"));
            assignments.assign("agent-9", new Assignment("evt-99", "GATE-B"));

            scan.scan("agent-a", ticket.id());
            scan.scan("agent-9", ticket.id());

            assertEquals(Level.INFO, records.get(0).getLevel());
            assertEquals(Level.WARNING, records.get(1).getLevel());
        }

        @Test
        void admission_is_only_logged_at_fine_level() {
            Ticket ticket = ticketForEvt42GateB();
            assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

            scan.scan("agent-1", ticket.id());

            assertEquals(Level.FINE, records.get(0).getLevel());
        }

        @Test
        void agent_id_cannot_forge_log_lines() {
            assignments.assign("agent-1\nFAKE decision=ADMITTED", new Assignment("evt-42", "GATE-B"));

            scan.scan("agent-1\nFAKE decision=ADMITTED", "does-not-exist");

            assertFalse(text(records.get(0)).contains("\n"), "CR/LF must be neutralised (log injection)");
        }
    }
}
