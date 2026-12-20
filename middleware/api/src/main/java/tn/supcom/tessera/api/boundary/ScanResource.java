package tn.supcom.tessera.api.boundary;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.SecurityContext;
import tn.supcom.tessera.api.control.ScanService;
import tn.supcom.tessera.api.domain.AdmissionResult;

/**
 * Scan / verification-and-consume endpoint. Restricted to gate agents. The
 * server decides and consumes atomically; a ticket is admitted once, and only by
 * an agent assigned to its event and gate. The agent is always the authenticated
 * caller, never a value from the request.
 */
@Path("/scan")
public class ScanResource {

    @Context
    SecurityContext securityContext;

    @Inject
    ScanService scanService;

    @POST
    @Path("/{id}")
    @RolesAllowed("AGENT")
    @Produces(MediaType.APPLICATION_JSON)
    public ScanResponse scan(@PathParam("id") String id) {
        String agentId = securityContext.getUserPrincipal().getName();
        AdmissionResult result = scanService.scan(agentId, id);
        return new ScanResponse(id, result.name(), result.admitted(), result.alert().name(), result.message());
    }
}
