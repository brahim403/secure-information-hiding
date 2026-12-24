package tn.supcom.tessera.api.domain;

/** Where a gate agent is working: one event and one gate. */
public record Assignment(String eventId, String gate) {

    public Assignment {
        if (eventId == null || eventId.isBlank() || gate == null || gate.isBlank()) {
            throw new IllegalArgumentException("eventId and gate are required");
        }
    }
}
