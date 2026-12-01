package tn.supcom.tessera.api.boundary;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record TokenRequest(
        @NotNull @Pattern(regexp = "[a-z0-9][a-z0-9-]{2,63}") String username,
        @NotNull @Pattern(regexp = "[0-9a-f]{56}") String clientHash,
        @NotNull @Pattern(regexp = "[A-Za-z0-9._~-]{43,128}") String codeVerifier,
        @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{43}") String codeChallenge) {
}
