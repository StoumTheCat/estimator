package org.example.estimator.api;

import jakarta.validation.constraints.NotBlank;

public record FinalizeRoundRequest(
        @NotBlank String participantId,
        @NotBlank String finalValue
) {
}
