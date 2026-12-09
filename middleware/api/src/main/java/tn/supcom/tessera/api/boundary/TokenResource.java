package tn.supcom.tessera.api.boundary;

import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import tn.supcom.tessera.api.control.IamService;
import tn.supcom.tessera.iam.PasswordHasher;

/**
 * Prototype credential endpoint. Returns a short-lived
 * PASETO access token and sets a hardened refresh cookie
 * ({@code HttpOnly; Secure; SameSite=Strict}).
 */
@Path("/iam/token")
public class TokenResource {

    @Inject
    IamService iamService;

    @POST
    @PermitAll
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response token(@NotNull @Valid TokenRequest request, @Context UriInfo uriInfo) {
        try {
            IamService.AuthResult result = iamService.authenticate(
                    request.username(), request.clientHash(), request.codeVerifier(), request.codeChallenge());

            NewCookie refreshCookie = new NewCookie.Builder("refresh_token")
                    .value(result.refreshToken())
                    .httpOnly(true)
                    .secure(true)
                    .sameSite(NewCookie.SameSite.STRICT)
                    .path(uriInfo.getBaseUri().resolve("iam").getRawPath())
                    .build();

            return Response.ok(new TokenResponse(result.accessToken(), "Bearer", result.expiresIn()))
                    .header("Cache-Control", "no-store")
                    .cookie(refreshCookie)
                    .build();
        } catch (SecurityException e) {
            // Uniform 401 (problem+json + WWW-Authenticate) via the global mapper;
            // no distinction between unknown user, bad password or throttling.
            throw new jakarta.ws.rs.NotAuthorizedException("Bearer");
        }
    }
}
