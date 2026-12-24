package tn.supcom.tessera.api.control;

import jakarta.enterprise.context.ApplicationScoped;
import tn.supcom.tessera.proof.Ed25519Signatures;

import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;

/**
 * Holds the Ed25519 ticket key pair (SEC-DC-01, SEC-NR-01). Issuance signs with
 * the private key; the scan only ever uses the public key. Only
 * {@link IssuanceService} may call {@link #signingKey()} (enforced by an
 * architecture test).
 *
 * <p>Known limit: the pair is generated at startup, so a restart makes every
 * ticket issued before it fail verification. A persistent key (credential store)
 * must replace it before any demo.</p>
 */
@ApplicationScoped
public class TicketKeys {

    private static final String KID = "k1";

    private final KeyPair keyPair = Ed25519Signatures.generateKeyPair();

    /** Id of the current key, written into every ticket's claims. */
    public String kid() {
        return KID;
    }

    /** Public key, used by the scan and by third parties to verify a ticket offline. */
    public PublicKey verificationKey() {
        return keyPair.getPublic();
    }

    PrivateKey signingKey() {
        return keyPair.getPrivate();
    }
}
