package tn.supcom.tessera.api.domain;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * An event and its time slots. A ticket's {@code slot} claim names one of these
 * slots; the ticket is only valid while that slot is open. (Owner and gates come
 * with event management, in a separate issue.)
 */
public record Event(String id, Map<String, Slot> slots) {

    public Event {
        if (id == null || id.isBlank() || slots == null) {
            throw new IllegalArgumentException("id and slots are required");
        }
        slots = Map.copyOf(slots);
    }

    public Optional<Slot> slot(String slotId) {
        return slotId == null ? Optional.empty() : Optional.ofNullable(slots.get(slotId));
    }

    /** A time window: open from {@code start} (included) to {@code end} (excluded). */
    public record Slot(Instant start, Instant end) {

        public Slot {
            if (start == null || end == null || !start.isBefore(end)) {
                throw new IllegalArgumentException("a slot needs a start before its end");
            }
        }

        public boolean isOpenAt(Instant time) {
            return !time.isBefore(start) && time.isBefore(end);
        }
    }
}
