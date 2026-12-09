package tn.supcom.tessera.api.log;

/**
 * Neutralises CR/LF, control characters and Unicode line/paragraph separators in
 * any user-derived value before it reaches a log line (SEC-AU-02, anti
 * log-injection / CRLF). Also caps length so one field cannot flood the logs.
 *
 * <p>Use with parameterised logging only; never pass secrets (passwords, client
 * hashes, tokens, keys, headers, bodies) to a logger at all.</p>
 */
public final class LogSanitizer {

    public static final int MAX_LENGTH = 512;
    private static final char LINE_SEPARATOR = (char) 0x2028;
    private static final char PARAGRAPH_SEPARATOR = (char) 0x2029;

    private LogSanitizer() {
    }

    public static String clean(String value) {
        if (value == null) {
            return "null";
        }
        String v = value.length() > MAX_LENGTH ? value.substring(0, MAX_LENGTH) + "~" : value;
        StringBuilder sb = new StringBuilder(v.length());
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            // CR, LF, U+2028, U+2029 and any ISO control char -> '_'; spaces are kept.
            boolean unsafe = c == '\n' || c == '\r'
                    || c == LINE_SEPARATOR || c == PARAGRAPH_SEPARATOR
                    || Character.isISOControl(c);
            sb.append(unsafe ? '_' : c);
        }
        return sb.toString();
    }
}
