package tn.supcom.tessera.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tn.supcom.tessera.api.control.AssignmentRepository;
import tn.supcom.tessera.api.control.IssuanceService;
import tn.supcom.tessera.api.control.ScanService;
import tn.supcom.tessera.api.control.TicketRepository;
import tn.supcom.tessera.api.domain.AdmissionResult;
import tn.supcom.tessera.api.domain.AdmissionResult.Alert;
import tn.supcom.tessera.api.domain.Assignment;
import tn.supcom.tessera.api.domain.Ticket;
import tn.supcom.tessera.api.domain.TicketStatus;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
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

    private AssignmentRepository assignments;
    private IssuanceService issuance;
    private ScanService scan;

    @BeforeEach
    void setUp() {
        TicketRepository tickets = new TicketRepository();
        assignments = new AssignmentRepository();
        issuance = new IssuanceService(tickets);
        scan = new ScanService(tickets, assignments);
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
    void unknown_ticket_is_refused() {
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.UNKNOWN_TICKET, scan.scan("agent-1", "does-not-exist"));
    }

    @Test
    void null_inputs_are_refused_without_exception() {
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        assertEquals(AdmissionResult.UNKNOWN_TICKET, scan.scan("agent-1", null));
        assertEquals(AdmissionResult.NOT_ASSIGNED, scan.scan(null, ticketForEvt42GateB().id()));
    }

    @Test
    void assignment_requires_event_and_gate() {
        assertThrows(IllegalArgumentException.class, () -> new Assignment("evt-42", " "));
        assertThrows(IllegalArgumentException.class, () -> new Assignment(null, "GATE-B"));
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
        void refusals_that_keep_the_ticket_say_so() {
            for (AdmissionResult r : List.of(AdmissionResult.WRONG_GATE, AdmissionResult.WRONG_EVENT,
                    AdmissionResult.NOT_ASSIGNED)) {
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
