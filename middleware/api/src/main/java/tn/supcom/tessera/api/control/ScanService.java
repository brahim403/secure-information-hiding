package tn.supcom.tessera.api.control;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tn.supcom.tessera.api.domain.AdmissionResult;
import tn.supcom.tessera.api.domain.Assignment;
import tn.supcom.tessera.api.domain.Ticket;
import tn.supcom.tessera.api.domain.TicketStatus;
import tn.supcom.tessera.api.log.LogSanitizer;
import tn.supcom.tessera.proof.Ed25519Signatures;
import tn.supcom.tessera.proof.TicketClaims;

import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Verifies and consumes a ticket. The decision is taken entirely server-side and
 * the consumption is atomic, so a captured/duplicated ticket can be admitted at
 * most once even under concurrent scans (SEC-NR-02, SEC-RD-01, AC-02/AC-10).
 *
 * <p>A ticket is only admitted by an agent assigned to the ticket's event and
 * gate, during the ticket's time slot, and only if its signed claims are intact.
 * Checks run in this order, and only the last one consumes the ticket:</p>
 * <ol>
 *   <li>agent has an assignment, else {@code NOT_ASSIGNED} (ticket not even looked up);</li>
 *   <li>ticket exists, else {@code DENIED} (generic: nothing is revealed about unknown codes);</li>
 *   <li>claims verify with the public key, else {@code INVALID_SIGNATURE} (before reading any
 *       claim, so a forger cannot rewrite the event to match the agent);</li>
 *   <li>ticket is for the agent's event, else {@code WRONG_EVENT};</li>
 *   <li>ticket is not already used, else {@code ALREADY_USED} (flagged even at the wrong gate);</li>
 *   <li>the ticket's slot is open now (injected clock), else {@code OUTSIDE_SLOT}; an unknown
 *       event or slot also gives {@code OUTSIDE_SLOT} (fail-closed);</li>
 *   <li>ticket is for the agent's gate, else {@code WRONG_GATE};</li>
 *   <li>atomic consume: {@code ADMITTED}, or {@code ALREADY_USED} if another scan won the race.</li>
 * </ol>
 *
 * <p>Every decision is audit-logged with the agent, the agent's post and the
 * result. The ticket id is never logged: it is a bearer secret.</p>
 */
@ApplicationScoped
public class ScanService {

    private static final Logger LOG = Logger.getLogger(ScanService.class.getName());

    @Inject
    TicketRepository repository;

    @Inject
    AssignmentRepository assignments;

    @Inject
    EventRepository events;

    /** Only the public key is used here; the private key stays with issuance. */
    @Inject
    TicketKeys keys;

    @Inject
    Clock clock;

    ScanService() {
        // for CDI proxying
    }

    public ScanService(TicketRepository repository, AssignmentRepository assignments,
                       EventRepository events, TicketKeys keys, Clock clock) {
        this.repository = repository;
        this.assignments = assignments;
        this.events = events;
        this.keys = keys;
        this.clock = clock;
    }

    public AdmissionResult scan(String agentId, String ticketId) {
        Optional<Assignment> post = assignments.find(agentId);
        AdmissionResult result = post.map(a -> decide(a, ticketId)).orElse(AdmissionResult.NOT_ASSIGNED);
        audit(agentId, post.orElse(null), result);
        return result;
    }

    private AdmissionResult decide(Assignment post, String ticketId) {
        Optional<Ticket> found = ticketId == null ? Optional.empty() : repository.find(ticketId);
        if (found.isEmpty()) {
            return AdmissionResult.DENIED;
        }
        Ticket ticket = found.get();
        TicketClaims claims = ticket.claims();
        if (!isAuthentic(ticket)) {
            return AdmissionResult.INVALID_SIGNATURE;
        }
        if (!post.eventId().equals(claims.eventId())) {
            return AdmissionResult.WRONG_EVENT;
        }
        if (ticket.status() == TicketStatus.CONSUMED) {
            return AdmissionResult.ALREADY_USED;
        }
        boolean slotOpen = events.find(claims.eventId())
                .flatMap(event -> event.slot(claims.slot()))
                .map(slot -> slot.isOpenAt(clock.instant()))
                .orElse(false);
        if (!slotOpen) {
            return AdmissionResult.OUTSIDE_SLOT;
        }
        if (!post.gate().equals(claims.gate())) {
            return AdmissionResult.WRONG_GATE;
        }
        return ticket.consume() ? AdmissionResult.ADMITTED : AdmissionResult.ALREADY_USED;
    }

    /**
     * True when the stored claims are exactly what the issuer signed: same ticket id,
     * a key id known to the key store (current or retired, #6), and a valid Ed25519
     * signature under that key's public key. An unknown key id is never trusted.
     */
    private boolean isAuthentic(Ticket ticket) {
        TicketClaims claims = ticket.claims();
        return ticket.id().equals(claims.ticketId())
                && Objects.equals(claims.kid(), ticket.kid())
                && keys.verificationKey(claims.kid())
                        .map(key -> Ed25519Signatures.verify(key, claims.canonicalBytes(), ticket.signature()))
                        .orElse(false);
    }

    private static void audit(String agentId, Assignment post, AdmissionResult result) {
        Level level = switch (result.alert()) {
            case NONE -> Level.FINE;
            case NOTICE -> Level.INFO;
            case WARNING -> Level.WARNING;
            case CRITICAL -> Level.SEVERE;
        };
        if (LOG.isLoggable(level)) {
            LOG.log(level, "scan decision={0} alert={1} agent={2} event={3} gate={4}", new Object[]{
                    result, result.alert(), LogSanitizer.clean(agentId),
                    post == null ? "-" : LogSanitizer.clean(post.eventId()),
                    post == null ? "-" : LogSanitizer.clean(post.gate())});
        }
    }
}
