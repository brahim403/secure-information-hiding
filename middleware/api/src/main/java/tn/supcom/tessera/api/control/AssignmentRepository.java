package tn.supcom.tessera.api.control;

import jakarta.enterprise.context.ApplicationScoped;
import tn.supcom.tessera.api.domain.Assignment;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** In-memory agent → assignment store (one current assignment per agent). */
@ApplicationScoped
public class AssignmentRepository {

    private final ConcurrentMap<String, Assignment> byAgent = new ConcurrentHashMap<>();

    /** Sets (or replaces) the agent's current assignment. */
    public void assign(String agentId, Assignment assignment) {
        byAgent.put(agentId, assignment);
    }

    public void unassign(String agentId) {
        byAgent.remove(agentId);
    }

    public Optional<Assignment> find(String agentId) {
        return agentId == null ? Optional.empty() : Optional.ofNullable(byAgent.get(agentId));
    }
}
