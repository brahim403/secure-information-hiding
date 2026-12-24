package tn.supcom.tessera.api.boundary;

import jakarta.ws.rs.core.SecurityContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.tessera.api.control.AssignmentRepository;
import tn.supcom.tessera.api.control.EventRepository;
import tn.supcom.tessera.api.control.IssuanceService;
import tn.supcom.tessera.api.control.ScanService;
import tn.supcom.tessera.api.control.TicketKeys;
import tn.supcom.tessera.api.control.TicketRepository;
import tn.supcom.tessera.api.domain.AdmissionResult;
import tn.supcom.tessera.api.domain.Assignment;
import tn.supcom.tessera.api.domain.Event;
import tn.supcom.tessera.api.domain.Ticket;

import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Scan endpoint + assignment endpoint, wired together as in production:
 * the scanning agent is the authenticated caller, and the admin places agents.
 */
class ScanResourceTest {

    private AssignmentRepository assignments;
    private IssuanceService issuance;
    private ScanResource scanResource;
    private AssignmentResource assignmentResource;

    @BeforeEach
    void setUp() {
        TicketRepository tickets = new TicketRepository();
        assignments = new AssignmentRepository();
        TicketKeys keys = TicketKeys.ephemeral();
        issuance = new IssuanceService(tickets, keys);
        EventRepository events = new EventRepository();
        events.save(new Event("evt-42", Map.of("slot-1", new Event.Slot(
                Instant.parse("2026-06-01T17:00:00Z"), Instant.parse("2026-06-01T23:00:00Z")))));
        Clock duringSlot = Clock.fixed(Instant.parse("2026-06-01T18:00:00Z"), ZoneOffset.UTC);

        scanResource = new ScanResource();
        scanResource.scanService = new ScanService(tickets, assignments, events, keys, duringSlot);

        assignmentResource = new AssignmentResource();
        assignmentResource.assignments = assignments;
    }

    private Ticket ticket() {
        return issuance.issue("organizer-1", "buyer-1", "evt-42", "GATE-B", "A-12", "slot-1");
    }

    @Test
    void response_carries_decision_alert_and_message() {
        Ticket ticket = ticket();
        assignmentResource.assign("agent-1", new AssignmentRequest("evt-42", "GATE-B"));
        scanResource.securityContext = loggedInAs("agent-1");

        ScanResponse first = scanResource.scan(ticket.id());
        ScanResponse second = scanResource.scan(ticket.id());

        assertEquals("ADMITTED", first.decision());
        assertTrue(first.admitted());
        assertEquals("NONE", first.alert());
        assertEquals(AdmissionResult.ADMITTED.message(), first.message());

        assertEquals("ALREADY_USED", second.decision());
        assertFalse(second.admitted());
        assertEquals("CRITICAL", second.alert());
        assertEquals(AdmissionResult.ALREADY_USED.message(), second.message());
    }

    @Test
    void agent_is_taken_from_the_token() {
        // agent-1 is posted at the right gate, agent-2 is not: the caller's identity decides.
        Ticket ticket = ticket();
        assignments.assign("agent-1", new Assignment("evt-42", "GATE-B"));

        scanResource.securityContext = loggedInAs("agent-2");
        assertEquals("NOT_ASSIGNED", scanResource.scan(ticket.id()).decision());

        scanResource.securityContext = loggedInAs("agent-1");
        assertEquals("ADMITTED", scanResource.scan(ticket.id()).decision());
    }

    @Test
    void assignment_enables_scanning_and_unassign_disables_it() {
        Ticket ticket = ticket();
        scanResource.securityContext = loggedInAs("agent-1");
        assertEquals("NOT_ASSIGNED", scanResource.scan(ticket.id()).decision());

        assignmentResource.assign("agent-1", new AssignmentRequest("evt-42", "GATE-A"));
        assertEquals("WRONG_GATE", scanResource.scan(ticket.id()).decision());

        assignmentResource.unassign("agent-1");
        assertEquals("NOT_ASSIGNED", scanResource.scan(ticket.id()).decision());

        assignmentResource.assign("agent-1", new AssignmentRequest("evt-42", "GATE-B"));
        assertEquals("ADMITTED", scanResource.scan(ticket.id()).decision());
    }

    private static SecurityContext loggedInAs(String subject) {
        return new SecurityContext() {
            @Override
            public Principal getUserPrincipal() {
                return () -> subject;
            }

            @Override
            public boolean isUserInRole(String role) {
                return "AGENT".equals(role);
            }

            @Override
            public boolean isSecure() {
                return true;
            }

            @Override
            public String getAuthenticationScheme() {
                return "Bearer";
            }
        };
    }
}
