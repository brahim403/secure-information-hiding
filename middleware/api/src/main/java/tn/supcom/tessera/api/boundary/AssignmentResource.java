package tn.supcom.tessera.api.boundary;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import tn.supcom.tessera.api.control.AssignmentRepository;
import tn.supcom.tessera.api.domain.Assignment;

/**
 * The platform admin places gate agents: which event and gate each agent scans at.
 * PUT sets or replaces the assignment; DELETE removes it. Both answer 204.
 *
 * <p>ADMIN only for now: events have no owner yet, so the server cannot check that
 * an organizer manages only their own agents. Any organizer could otherwise remove
 * another organizer's agents and block the entrance (denial of service).</p>
 */
@Path("/assignments")
public class AssignmentResource {

    /** Same rule as IAM usernames. */
    private static final String AGENT_ID = "[a-z0-9][a-z0-9-]{2,63}";

    @Inject
    AssignmentRepository assignments;

    @PUT
    @Path("/{agentId}")
    @RolesAllowed("ADMIN")
    @Consumes(MediaType.APPLICATION_JSON)
    public void assign(@PathParam("agentId") @Pattern(regexp = AGENT_ID) String agentId,
                       @NotNull @Valid AssignmentRequest request) {
        assignments.assign(agentId, new Assignment(request.eventId(), request.gate()));
    }

    @DELETE
    @Path("/{agentId}")
    @RolesAllowed("ADMIN")
    public void unassign(@PathParam("agentId") @Pattern(regexp = AGENT_ID) String agentId) {
        assignments.unassign(agentId);
    }
}
