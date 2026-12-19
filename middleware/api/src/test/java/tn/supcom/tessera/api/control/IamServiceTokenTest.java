package tn.supcom.tessera.api.control;

import jakarta.json.Json;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tn.supcom.tessera.iam.PasetoV4Public;
import tn.supcom.tessera.iam.Pkce;
import tn.supcom.tessera.iam.PasswordHasher;
import tn.supcom.tessera.iam.SigningKeyRing;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression tests for FIXME(#12): every freshly issued access token was rejected.
 *
 * authenticate() writes "exp" as an ISO-8601 string, validate() reads it with
 * getJsonNumber() -> ClassCastException -> AccessControlFilter's catch(RuntimeException)
 * -> deny() -> HTTP 403 on every protected endpoint, whatever the role.
 */
class IamServiceTokenTest {

    private static final String CLIENT_HASH = "ab".repeat(28); // 56 hex chars

    @BeforeAll
    static void enableDemo() {
        System.setProperty("tessera.demo.enabled", "true");
    }

    @AfterAll
    static void disableDemo() {
        System.clearProperty("tessera.demo.enabled");
    }

    /** Fresh token straight out of authenticate() must validate, for every role. */
    @ParameterizedTest
    @ValueSource(strings = {"ORGANIZER", "AGENT", "BUYER", "AUDITOR", "ADMIN"})
    void freshlyIssuedToken_isAccepted(String role) throws Exception {
        IamService iam = new IamService();
        String username = "user-" + role.toLowerCase();
        putUser(iam, username, role);

        String verifier = Pkce.createVerifier();
        IamService.AuthResult auth = iam.authenticate(username, CLIENT_HASH, verifier, Pkce.challengeFor(verifier));

        // Before the fix this throws ClassCastException (-> 403 in AccessControlFilter).
        Optional<IamService.Principal> principal = assertDoesNotThrow(() -> iam.validate(auth.accessToken()),
                "validate() threw: this is what AccessControlFilter turns into a 403");

        assertTrue(principal.isPresent(), "a fresh, unexpired token must be accepted");
        assertEquals(username, principal.get().subject());
        assertEquals(role, principal.get().role());
    }

    /** Guard for the fix: an expired token must still be rejected (empty, not an exception). */
    @Test
    void expiredToken_isRejectedWithoutException() throws Exception {
        IamService iam = new IamService();
        long past = Instant.now().minusSeconds(60).getEpochSecond();
        String token = signWithServiceKey(iam, Json.createObjectBuilder()
                .add("sub", "agent-1").add("role", "AGENT").add("exp", past)
                .add("iss", "tessera-iam").add("aud", "tessera-api").build().toString());

        Optional<IamService.Principal> principal = assertDoesNotThrow(() -> iam.validate(token));
        assertTrue(principal.isEmpty(), "an expired token must be rejected");
    }

    // --- helpers (reflection, because users/keyRing are private and seeding reads env vars) ---

    @SuppressWarnings("unchecked")
    private static void putUser(IamService iam, String username, String role) throws Exception {
        Class<?> userClass = Class.forName(IamService.class.getName() + "$User");
        Constructor<?> ctor = userClass.getDeclaredConstructor(String.class, String.class, String.class);
        ctor.setAccessible(true);
        Object user = ctor.newInstance(username, PasswordHasher.hash(CLIENT_HASH), role);

        Field usersField = IamService.class.getDeclaredField("users");
        usersField.setAccessible(true);
        ((Map<String, Object>) usersField.get(iam)).put(username, user);
    }

    private static String signWithServiceKey(IamService iam, String payload) throws Exception {
        Field keyRingField = IamService.class.getDeclaredField("keyRing");
        keyRingField.setAccessible(true);
        SigningKeyRing ring = (SigningKeyRing) keyRingField.get(iam);
        return PasetoV4Public.sign(payload.getBytes(StandardCharsets.UTF_8), ring.current().getPrivate(), new byte[0]);
    }
}
