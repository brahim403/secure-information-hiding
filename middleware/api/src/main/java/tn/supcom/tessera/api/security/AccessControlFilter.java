package tn.supcom.tessera.api.security;

import jakarta.annotation.Priority;
import jakarta.annotation.security.DenyAll;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.ext.Provider;
import tn.supcom.tessera.api.control.IamService;
import tn.supcom.tessera.api.error.ProblemDetails;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.security.Principal;
import java.util.Arrays;
import java.util.Optional;

/**
 * Enforces the access-control annotations against the PASETO bearer token
 * (SEC-AZ-01). {@code @PermitAll} passes through; {@code @DenyAll} is 403;
 * {@code @RolesAllowed} requires a valid token whose role is in the allowed set,
 * otherwise 401 (no/invalid token) or 403 (wrong role).
 */
@Provider
@Priority(Priorities.AUTHORIZATION)
public class AccessControlFilter implements ContainerRequestFilter {

    @Context
    ResourceInfo resourceInfo;

    @Inject
    IamService iamService;

    @Override
    public void filter(ContainerRequestContext ctx) {
        try {
            Method method = resourceInfo.getResourceMethod();
            if (method == null) {
                deny(ctx);
                return;
            }
            Class<?> resource = resourceInfo.getResourceClass();
            int methodPolicies = policyCount(method);
            if (methodPolicies > 1 || policyCount(resource) > 1) {
                deny(ctx);
                return;
            }
            AnnotatedElement policy = methodPolicies == 1 ? method : resource;
            if (policy.isAnnotationPresent(PermitAll.class)) {
                return;
            }
            RolesAllowed rolesAllowed = policy.getAnnotation(RolesAllowed.class);
            if (rolesAllowed == null || rolesAllowed.value().length == 0) {
                deny(ctx);
                return;
            }

            String token = bearerToken(ctx);
            Optional<IamService.Principal> principal =
                    token == null ? Optional.empty() : iamService.validate(token);
            if (principal.isEmpty()) {
                ctx.abortWith(ProblemDetails.builder(401, ProblemDetails.newCorrelationId())
                        .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer").build());
                return;
            }
            String role = principal.get().role();
            if (Arrays.stream(rolesAllowed.value()).noneMatch(role::equals)) {
                deny(ctx);
                return;
            }
            ctx.setSecurityContext(securityContext(principal.get(), ctx.getUriInfo().getRequestUri().getScheme()));
        } catch (RuntimeException unexpected) {
            // Fail-closed: any unexpected error in the access filter denies the request.
            deny(ctx);
        }
    }
    
//{CHECKME}isAnnotationPresent() does not automatically inspect every possible annotation location. 
// Check if theres is annotations coming from  parent classes.

   private static int policyCount(AnnotatedElement element) {
        int count = 0;

        if (element.isAnnotationPresent(PermitAll.class)) count++;
        if (element.isAnnotationPresent(DenyAll.class)) count++;
        if (element.isAnnotationPresent(RolesAllowed.class)) count++;

        return count;
    }

    private static void deny(ContainerRequestContext ctx) {
        ctx.abortWith(ProblemDetails.response(403));
    }

    private static String bearerToken(ContainerRequestContext ctx) {
        String header = ctx.getHeaderString(HttpHeaders.AUTHORIZATION);
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return header.substring(7).trim();
        }
        return null;
    }

    private static SecurityContext securityContext(IamService.Principal p, String scheme) {
        Principal principal = p::subject;
        return new SecurityContext() {
            @Override
            public Principal getUserPrincipal() {
                return principal;
            }

            @Override
            public boolean isUserInRole(String role) {
                return p.role().equals(role);
            }

            @Override
            public boolean isSecure() {
                return "https".equalsIgnoreCase(scheme);
            }

            @Override
            public String getAuthenticationScheme() {
                return "BEARER";
            }
        };
    }
}
