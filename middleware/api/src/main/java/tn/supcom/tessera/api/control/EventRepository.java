package tn.supcom.tessera.api.control;

import jakarta.enterprise.context.ApplicationScoped;
import tn.supcom.tessera.api.domain.Event;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** In-memory event store (replaced by JPA/PostgreSQL in production). */
@ApplicationScoped
public class EventRepository {

    private final ConcurrentMap<String, Event> byId = new ConcurrentHashMap<>();

    public void save(Event event) {
        byId.put(event.id(), event);
    }

    public Optional<Event> find(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(byId.get(id));
    }
}
