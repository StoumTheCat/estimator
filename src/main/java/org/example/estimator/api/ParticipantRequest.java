package org.example.estimator.api;

import jakarta.validation.constraints.NotBlank;

public record ParticipantRequest(
        @NotBlank String participantId
) {
}
