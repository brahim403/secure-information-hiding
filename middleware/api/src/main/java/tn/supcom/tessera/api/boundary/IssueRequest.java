package tn.supcom.tessera.api.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Issuance request DTO. Every field is signed into the ticket, so all are bounded. */
public record IssueRequest(
        @NotBlank @Pattern(regexp = "[a-z0-9][a-z0-9-]{2,63}") String ownerId, // same rule as IAM usernames
        @NotBlank @Size(max = 64) String eventId,
        @NotBlank @Size(max = 32) String gate,
        @NotBlank @Size(max = 16) String seat,
        @NotBlank @Size(max = 32) String slot) {
}
