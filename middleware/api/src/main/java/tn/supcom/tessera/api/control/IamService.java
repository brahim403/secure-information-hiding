package tn.supcom.tessera.api.control;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import tn.supcom.tessera.iam.LoginThrottle;
import tn.supcom.tessera.iam.PasswordHasher;
import tn.supcom.tessera.iam.Pkce;
import tn.supcom.tessera.iam.RefreshTokenService;
import tn.supcom.tessera.iam.SigningKeyRing;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;

/**
 * Identity service: authenticates users (PKCE + Argon2id), issues short-lived
 * PASETO v4.public access tokens plus a rotating refresh token, and validates
 * presented access tokens. A demo user set is seeded in memory; a real identity
 * store replaces it later.
 */
@ApplicationScoped
public class IamService {

    public static final String STATIC_SALT = "tessera-client-salt";
    private static final long ACCESS_TTL_SECONDS = 300;
    private static final String ISSUER = "tessera-iam";
    private static final String AUDIENCE = "tessera-api";
    private static final Set<String> ROLES = Set.of("BUYER", "ORGANIZER", "AGENT", "AUDITOR", "ADMIN");

    private final SigningKeyRing keyRing = new SigningKeyRing();
    private final RefreshTokenService refreshTokens = new RefreshTokenService();
    private final Semaphore passwordOperations = new Semaphore(2);
    private final LoginThrottle throttle = new LoginThrottle();
    private final Map<String, User> users = new ConcurrentHashMap<>();

    private record User(String username, String argon2, String role) {
    }

    public record AuthResult(String accessToken, String refreshToken, long expiresIn) {
    }

    public record Principal(String subject, String role) {
    }

    @PostConstruct
    void seedDemoUsers() {
        if (Boolean.getBoolean("tessera.demo.enabled")) {
            addDemoUser("organizer-1", "TESSERA_DEMO_ORGANIZER_PREHASH", "ORGANIZER");
            addDemoUser("agent-1", "TESSERA_DEMO_AGENT_PREHASH", "AGENT");
        }
    }

    private void addDemoUser(String username, String variable, String role) {
        String clientHash = System.getenv(variable);
        if (clientHash != null) {
            users.put(username, new User(username, PasswordHasher.hash(clientHash), role));
        }
    }

    /** Prototype authentication. The verifier check does not implement the authorization code grant. */
    public AuthResult authenticate(String username, String clientHash, String verifier, String challenge) {
        if (!Boolean.getBoolean("tessera.demo.enabled")
                || username == null || !username.matches("[a-z0-9][a-z0-9-]{2,63}")
                || !PasswordHasher.isClientHash(clientHash)
                || !Pkce.verify(verifier, challenge)) {
            throw new SecurityException("invalid PKCE");
        }
        if (throttle.isLocked(username)) {
            throw new SecurityException("temporarily locked");
        }
        User user = users.get(username);
        boolean ok;
        if (user == null) {
            PasswordHasher.dummyVerify(clientHash); // constant-time: hide account existence
            ok = false;
        } else {
            ok = PasswordHasher.verify(clientHash, user.argon2());
        }
        if (!ok) {
            throttle.recordFailure(username);
            throw new SecurityException("invalid credentials");
        }
        throttle.reset(username);

        String exp = Instant.now().plusSeconds(ACCESS_TTL_SECONDS).toString();
        String payload = Json.createObjectBuilder().add("sub", username)
                .add("role", user.role()).add("exp", exp).add("iss", ISSUER).add("aud", AUDIENCE).build().toString();
        String accessToken = tn.supcom.tessera.iam.PasetoV4Public.sign(
                payload.getBytes(StandardCharsets.UTF_8), keyRing.current().getPrivate(), new byte[0]);
        RefreshTokenService.Issued refresh = refreshTokens.issueNewFamily(username);
        return new AuthResult(accessToken, refresh.token(), ACCESS_TTL_SECONDS);
    }

    /** Validates a PASETO access token and returns the caller principal, if valid and unexpired. */
    // FIXME(#12): exp is written as an ISO string here but read as a number in validate() → ClassCastException → 403
    public Optional<Principal> validate(String accessToken) {
        return keyRing.verify(accessToken).flatMap(payload -> {
            JsonObject claims = Json.createReader(new ByteArrayInputStream(payload)).readObject();
            if (claims.getJsonNumber("exp").longValue() < Instant.now().getEpochSecond()) {
                return Optional.empty();
            }
            return Optional.of(new Principal(claims.getString("sub"), claims.getString("role")));
        });
    }

    public String jwks() {
        return keyRing.jwks();
    }
}
