package tn.supcom.tessera.api.boundary;

/**
 * Scan decision DTO (minimal, no personal data).
 *
 * @param decision machine-readable result, e.g. {@code ADMITTED}, {@code WRONG_GATE}
 * @param admitted true only when the holder may enter
 * @param alert    {@code NONE}, {@code NOTICE}, {@code WARNING} or {@code CRITICAL}
 * @param message  what the gate agent should do
 */
public record ScanResponse(
        String ticketId,
        String decision,
        boolean admitted,
        String alert,
        String message) {
}
