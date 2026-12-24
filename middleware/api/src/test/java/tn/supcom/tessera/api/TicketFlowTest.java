package tn.supcom.tessera.api;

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
import tn.supcom.tessera.api.domain.TicketStatus;
import tn.supcom.tessera.proof.Ed25519Signatures;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Negative / attack tests for the ticketing core (AC-02, AC-04). */
class TicketFlowTest {

    private static final String AGENT = "agent-1";

    private IssuanceService issuance;
    private ScanService scan;

    private Ticket freshTicket() {
        TicketRepository repo = new TicketRepository();
        TicketKeys keys = TicketKeys.ephemeral();
        issuance = new IssuanceService(repo, keys);
        AssignmentRepository assignments = new AssignmentRepository();
        assignments.assign(AGENT, new Assignment("evt-42", "GATE-B"));
        EventRepository events = new EventRepository();
        events.save(new Event("evt-42", Map.of("slot-1", new Event.Slot(
                Instant.parse("2026-06-01T17:00:00Z"), Instant.parse("2026-06-01T23:00:00Z")))));
        Clock duringSlot = Clock.fixed(Instant.parse("2026-06-01T18:00:00Z"), ZoneOffset.UTC);
        scan = new ScanService(repo, assignments, events, keys, duringSlot);
        return issuance.issue("organizer-1", "buyer-1", "evt-42", "GATE-B", "A-12", "slot-1");
    }

    @Test
    void hundred_concurrent_scans_admit_exactly_once() throws Exception {
        Ticket ticket = freshTicket();
        int threads = 100;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger admitted = new AtomicInteger();
        AtomicInteger alreadyUsed = new AtomicInteger();
        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    AdmissionResult result = scan.scan(AGENT, ticket.id());
                    if (result == AdmissionResult.ADMITTED) {
                        admitted.incrementAndGet();
                    } else if (result == AdmissionResult.ALREADY_USED) {
                        alreadyUsed.incrementAndGet();
                    }
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS));
        assertEquals(1, admitted.get(), "exactly one scan must be admitted");
        assertEquals(threads - 1, alreadyUsed.get(), "every losing scan must report ALREADY_USED");
        assertEquals(TicketStatus.CONSUMED, ticket.status());
    }

    @Test
    void second_scan_is_denied() {
        Ticket ticket = freshTicket();
        assertEquals(AdmissionResult.ADMITTED, scan.scan(AGENT, ticket.id()));
        assertEquals(AdmissionResult.ALREADY_USED, scan.scan(AGENT, ticket.id()));
    }

    @Test
    void idor_cross_user_lookup_returns_empty() {
        Ticket ticket = freshTicket();
        TicketRepository repo = new TicketRepository();
        repo.save(ticket);
        assertTrue(repo.findForHolder(ticket.id(), "buyer-1").isPresent());
        assertTrue(repo.findForHolder(ticket.id(), "attacker-9").isEmpty(),
                "another user must not reach this ticket (BOLA/IDOR)");
    }

    @Test
    void tampered_claims_fail_signature_verification() {
        Ticket ticket = freshTicket();
        byte[] signed = ticket.claims().canonicalBytes();
        assertTrue(Ed25519Signatures.verify(issuance.publicKey(), signed, ticket.signature()));

        byte[] tampered = signed.clone();
        tampered[tampered.length / 2] ^= 0x01;
        assertFalse(Ed25519Signatures.verify(issuance.publicKey(), tampered, ticket.signature()));
    }

    @Test
    void unknown_ticket_is_denied() {
        freshTicket();
        assertEquals(AdmissionResult.DENIED, scan.scan(AGENT, "does-not-exist"));
    }
}
