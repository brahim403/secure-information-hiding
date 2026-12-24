package tn.supcom.tessera.api.boundary;

import jakarta.ws.rs.core.SecurityContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.tessera.api.control.IssuanceService;
import tn.supcom.tessera.api.control.TicketKeys;
import tn.supcom.tessera.api.control.TicketRepository;
import tn.supcom.tessera.api.domain.Ticket;
import tn.supcom.tessera.proof.Ed25519Signatures;

import java.security.Principal;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Issuance endpoint: the organizer comes from the authenticated principal,
 * the owner comes from the request body, and the two are never mixed up.
 */
class IssuanceResourceTest {

    private TicketRepository repository;
    private IssuanceService service;
    private IssuanceResource resource;

    @BeforeEach
    void setUp() {
        repository = new TicketRepository();
        service = new IssuanceService(repository, TicketKeys.ephemeral());
        resource = new IssuanceResource();
        resource.issuanceService = service;
        resource.securityContext = loggedInAs("organizer-1", "ORGANIZER");
    }

    @Test
    void issuer_comes_from_token_and_owner_from_body() {
        IssueResponse response = resource.issue(new IssueRequest("buyer-1", "evt-42", "GATE-B", "A-12", "slot-1"));

        Ticket saved = repository.find(response.id()).orElseThrow();
        assertEquals("organizer-1", saved.issuedBy(), "issuedBy must be the authenticated organizer");
        assertEquals("buyer-1", saved.ownerId(), "the buyer from the request must own the ticket");
    }

    @Test
    void ticket_belongs_to_buyer_not_organizer() {
        IssueResponse response = resource.issue(new IssueRequest("buyer-1", "evt-42", "GATE-B", "A-12", "slot-1"));

        assertTrue(repository.findForHolder(response.id(), "buyer-1").isPresent());
        assertTrue(repository.findForHolder(response.id(), "organizer-1").isEmpty(),
                "the organizer must not become the ticket holder");
    }

    @Test
    void response_matches_stored_ticket_and_signature_verifies() {
        IssueResponse response = resource.issue(new IssueRequest("buyer-1", "evt-42", "GATE-B", "A-12", "slot-1"));

        Ticket saved = repository.find(response.id()).orElseThrow();
        byte[] signature = Base64.getDecoder().decode(response.signatureBase64());
        assertEquals("ISSUED", response.status());
        assertEquals(saved.kid(), response.kid());
        assertArrayEquals(saved.signature(), signature);
        assertTrue(Ed25519Signatures.verify(service.publicKey(), saved.claims().canonicalBytes(), signature),
                "the returned signature must verify against the issuer's public key");
    }

    @Test
    void a_body_cannot_spoof_the_issuer() {
        // Even if a buyer id looks like an organizer, issuedBy still comes from the token.
        resource.securityContext = loggedInAs("organizer-2", "ORGANIZER");
        IssueResponse response = resource.issue(new IssueRequest("organizer-1", "evt-42", "GATE-B", "A-12", "slot-1"));

        assertEquals("organizer-2", repository.find(response.id()).orElseThrow().issuedBy());
    }

    private static SecurityContext loggedInAs(String subject, String role) {
        return new SecurityContext() {
            @Override
            public Principal getUserPrincipal() {
                return () -> subject;
            }

            @Override
            public boolean isUserInRole(String r) {
                return role.equals(r);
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
