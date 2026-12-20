package tn.supcom.tessera.api.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Assignment request DTO: the event and gate an agent will scan at. Same bounds as {@link IssueRequest}. */
public record AssignmentRequest(
        @NotBlank @Size(max = 64) String eventId,
        @NotBlank @Size(max = 32) String gate) {
}
