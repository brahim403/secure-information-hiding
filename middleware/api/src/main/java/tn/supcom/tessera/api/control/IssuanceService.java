package tn.supcom.tessera.api.control;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tn.supcom.tessera.api.domain.Ticket;
import tn.supcom.tessera.proof.Ed25519Signatures;
import tn.supcom.tessera.proof.TicketClaims;

import java.security.PublicKey;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Issues tickets: generates an opaque id, builds canonical claims, signs them
 * with Ed25519 (SEC-DC-01, SEC-NR-01) and stores the ticket. The key pair lives in
 * {@link TicketKeys}; only this class uses its private key.
 */
@ApplicationScoped
public class IssuanceService {

    private static final SecureRandom RANDOM = new SecureRandom();

    @Inject
    TicketRepository repository;

    @Inject
    TicketKeys keys;

    IssuanceService() {
        // for CDI proxying
    }

    /** Issuance with its own fresh key pair (for tests that do not scan). */
    public IssuanceService(TicketRepository repository) {
        this(repository, new TicketKeys());
    }

    public IssuanceService(TicketRepository repository, TicketKeys keys) {
        this.repository = repository;
        this.keys = keys;
    }

    public Ticket issue(String organizerId, String ownerId, String eventId, String gate, String seat, String slot){
        String id = opaqueId();
        TicketClaims claims = new TicketClaims(id, eventId, gate, seat, slot, 1, keys.kid());
        byte[] signature = Ed25519Signatures.sign(keys.signingKey(), claims.canonicalBytes());
        Ticket ticket = new Ticket(id, ownerId, organizerId, keys.kid(), claims, signature);
        repository.save(ticket);
        return ticket;
    }

    /** Public key so a third party can verify a ticket offline (non-repudiation). */
    public PublicKey publicKey() {
        return keys.verificationKey();
    }

    private static String opaqueId() {
        byte[] bytes = new byte[16]; // 128-bit opaque, no personal data
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
