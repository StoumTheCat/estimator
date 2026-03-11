package org.example.estimator.api;

import jakarta.validation.constraints.NotBlank;

public record VoteRequest(
        @NotBlank String participantId,
        @NotBlank String value
) {
}
