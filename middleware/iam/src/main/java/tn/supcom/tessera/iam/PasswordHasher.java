package tn.supcom.tessera.iam;

import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;

/** Argon2id storage for the browser-derived credential. */
public final class PasswordHasher {

    public static final int MEMORY_KIB = 19_456; // 19 MiB
    public static final int ITERATIONS = 2;
    public static final int PARALLELISM = 1;
    public static final int HASH_LENGTH = 32;
    private static final int SALT_LENGTH = 16;
    private static final String PHC_PREFIX = "$argon2id$v=19$m=" + MEMORY_KIB
            + ",t=" + ITERATIONS + ",p=" + PARALLELISM + "$";

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder B64 = Base64.getEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getDecoder();
    private static final byte[] DUMMY_SALT = new byte[SALT_LENGTH];

    private PasswordHasher() {
    }

    public static boolean isClientHash(String value) {
        return value != null && value.length() == 56 && value.matches("[0-9a-f]{56}");
    }

    /** Argon2id hash in PHC string form. */
    public static String hash(String clientHashHex) {
        if (!isClientHash(clientHashHex)) {
            throw new IllegalArgumentException("invalid client hash");
        }
        byte[] salt = new byte[SALT_LENGTH];
        RANDOM.nextBytes(salt);
        byte[] input = HexFormat.of().parseHex(clientHashHex);
        byte[] raw = null;
        try {
            raw = argon2(Argon2Parameters.ARGON2_id, input, salt);
            return PHC_PREFIX + B64.encodeToString(salt) + "$" + B64.encodeToString(raw);
        } finally {
            Arrays.fill(input, (byte) 0);
            if (raw != null) {
                Arrays.fill(raw, (byte) 0);
            }
        }
    }

    public static boolean verify(String clientHashHex, String stored) {
        if (!isClientHash(clientHashHex)) {
            return false;
        }
        if (stored == null || stored.length() != PHC_PREFIX.length() + 22 + 1 + 43
                || !stored.startsWith(PHC_PREFIX) || stored.charAt(PHC_PREFIX.length() + 22) != '$') {
            return false;
        }
        String saltText = stored.substring(PHC_PREFIX.length(), PHC_PREFIX.length() + 22);
        String hashText = stored.substring(PHC_PREFIX.length() + 23);
        byte[] expected;
        byte[] salt;
        try {
            salt = B64D.decode(saltText);
            expected = B64D.decode(hashText);
        } catch (IllegalArgumentException ex) {
            return false;
        }
        byte[] input = HexFormat.of().parseHex(clientHashHex);
        byte[] actual = null;
        try {
            if (!B64.encodeToString(salt).equals(saltText) || !B64.encodeToString(expected).equals(hashText)) {
                return false;
            }
            actual = argon2(Argon2Parameters.ARGON2_id, input, salt);
            return MessageDigest.isEqual(expected, actual);
        } finally {
            Arrays.fill(input, (byte) 0);
            Arrays.fill(expected, (byte) 0);
            if (actual != null) {
                Arrays.fill(actual, (byte) 0);
            }
        }
    }

    public static void dummyVerify(String clientHashHex) {
        if (!isClientHash(clientHashHex)) {
            return;
        }
        byte[] input = HexFormat.of().parseHex(clientHashHex);
        try {
            Arrays.fill(argon2(Argon2Parameters.ARGON2_id, input, DUMMY_SALT), (byte) 0);
        } finally {
            Arrays.fill(input, (byte) 0);
        }
    }

    /** Exposed for the i/d/id benchmark; {@code type} = Argon2Parameters.ARGON2_i/_d/_id. */
    public static byte[] argon2(int type, byte[] input, byte[] salt) {
        Argon2Parameters params = new Argon2Parameters.Builder(type)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withMemoryAsKB(MEMORY_KIB)
                .withIterations(ITERATIONS)
                .withParallelism(PARALLELISM)
                .withSalt(salt)
                .build();
        Argon2BytesGenerator gen = new Argon2BytesGenerator();
        gen.init(params);
        byte[] out = new byte[HASH_LENGTH];
        gen.generateBytes(input, out);
        return out;
    }
}
