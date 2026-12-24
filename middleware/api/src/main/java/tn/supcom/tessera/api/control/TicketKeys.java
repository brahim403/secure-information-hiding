package tn.supcom.tessera.api.control;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Startup;
import tn.supcom.tessera.proof.Ed25519Signatures;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.cert.Certificate;
import java.security.interfaces.EdECKey;
import java.security.spec.NamedParameterSpec;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Holds the Ed25519 ticket keys (SEC-DC-01, SEC-NR-01). Issuance signs with the
 * current private key; the scan only ever uses public keys. Only
 * {@link IssuanceService} may call {@link #signingKey()} (enforced by an
 * architecture test).
 *
 * <p>The keys are loaded from a PKCS#12 key store made with {@code keytool}, never
 * generated at startup, so tickets keep verifying after a restart (issue #6). The
 * key id ({@code kid}) of a key is its alias in the store. Every Ed25519 key in the
 * store verifies tickets; only the one named by {@value #CURRENT_KEY} signs new
 * ones. Rotating means adding a key to the store and pointing that setting at it:
 * tickets signed with the old key stay valid while it remains in the store.</p>
 *
 * <p>Fail-closed: if the store is missing, unreadable or inconsistent, the
 * deployment fails at startup (the bean is created eagerly) rather than silently
 * generating a key.</p>
 */
@ApplicationScoped
public class TicketKeys {

    /** System property: path of the PKCS#12 key store. */
    public static final String KEYSTORE_PATH = "tessera.ticket.keystore.path";
    /** System property: password of the key store (and of its keys). */
    public static final String KEYSTORE_PASSWORD = "tessera.ticket.keystore.password";
    /** System property: alias of the key that signs new tickets. */
    public static final String CURRENT_KEY = "tessera.ticket.key.current";

    private static final byte[] SELF_TEST = "tessera-ticket-key-self-test".getBytes(StandardCharsets.UTF_8);

    private String currentKid;
    private PrivateKey signingKey;
    private Map<String, PublicKey> verificationKeys;

    TicketKeys() {
        // for CDI; the keys are loaded by load()
    }

    private TicketKeys(String currentKid, PrivateKey signingKey, Map<String, PublicKey> verificationKeys) {
        this.currentKid = currentKid;
        this.signingKey = signingKey;
        this.verificationKeys = Collections.unmodifiableMap(verificationKeys);
    }

    @PostConstruct
    void load() {
        TicketKeys loaded = fromConfiguration(System::getProperty);
        this.currentKid = loaded.currentKid;
        this.signingKey = loaded.signingKey;
        this.verificationKeys = loaded.verificationKeys;
    }

    /** Creates the bean at deployment so a bad key store fails the deploy, not the first scan. */
    void loadAtStartup(@Observes Startup startup) {
        kid();
    }

    /** Loads the keys from the three settings above, read through {@code settings}. */
    static TicketKeys fromConfiguration(UnaryOperator<String> settings) {
        String path = required(settings, KEYSTORE_PATH);
        String password = required(settings, KEYSTORE_PASSWORD);
        String current = required(settings, CURRENT_KEY);
        char[] secret = password.toCharArray();
        try {
            return fromKeyStore(Path.of(path), secret, current);
        } finally {
            Arrays.fill(secret, '\0');
        }
    }

    /**
     * Loads every Ed25519 key of a PKCS#12 store; {@code currentKid} names the one
     * that signs. Error messages never contain the password.
     */
    public static TicketKeys fromKeyStore(Path path, char[] password, String currentKid) {
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException("Ticket key store not found: " + path);
        }
        KeyStore store;
        try (InputStream in = Files.newInputStream(path)) {
            store = KeyStore.getInstance("PKCS12");
            store.load(in, password);
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Cannot open the ticket key store " + path
                    + " (wrong password or corrupt file)", e);
        }
        try {
            Map<String, PublicKey> publicKeys = new HashMap<>();
            for (String alias : Collections.list(store.aliases())) {
                Certificate certificate = store.isKeyEntry(alias) ? store.getCertificate(alias) : null;
                if (certificate != null && isEd25519(certificate.getPublicKey())) {
                    publicKeys.put(alias, certificate.getPublicKey());
                }
            }
            if (!publicKeys.containsKey(currentKid)) {
                throw new IllegalStateException("No Ed25519 key with alias '" + currentKid
                        + "' in the ticket key store " + path);
            }
            Key key = store.getKey(currentKid, password);
            if (!(key instanceof PrivateKey privateKey) || !isEd25519(privateKey)) {
                throw new IllegalStateException("Key '" + currentKid + "' is not an Ed25519 private key");
            }
            byte[] signature = Ed25519Signatures.sign(privateKey, SELF_TEST);
            if (!Ed25519Signatures.verify(publicKeys.get(currentKid), SELF_TEST, signature)) {
                throw new IllegalStateException("Key '" + currentKid + "' does not match its certificate");
            }
            return new TicketKeys(currentKid, privateKey, publicKeys);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot read key '" + currentKid + "' from the ticket key store", e);
        }
    }

    /**
     * A fresh in-memory key with a random id, for tests only: tickets it signs die
     * with it. Main code must not call it (enforced by an architecture test).
     */
    public static TicketKeys ephemeral() {
        KeyPair pair = Ed25519Signatures.generateKeyPair();
        String kid = "ephemeral-" + UUID.randomUUID();
        return new TicketKeys(kid, pair.getPrivate(), Map.of(kid, pair.getPublic()));
    }

    /** Id of the current key, written into every new ticket's claims. */
    public String kid() {
        return currentKid;
    }

    /** Current public key, so a third party can verify a new ticket offline. */
    public PublicKey verificationKey() {
        return verificationKeys.get(currentKid);
    }

    /** Public key for a key id, current or retired; empty when the id is unknown. */
    public Optional<PublicKey> verificationKey(String kid) {
        return kid == null ? Optional.empty() : Optional.ofNullable(verificationKeys.get(kid));
    }

    PrivateKey signingKey() {
        return signingKey;
    }

    private static boolean isEd25519(Key key) {
        return key instanceof EdECKey edKey
                && NamedParameterSpec.ED25519.getName().equalsIgnoreCase(edKey.getParams().getName());
    }

    private static String required(UnaryOperator<String> settings, String name) {
        String value = settings.apply(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing setting " + name + " (ticket signing key store)");
        }
        return value;
    }
}
