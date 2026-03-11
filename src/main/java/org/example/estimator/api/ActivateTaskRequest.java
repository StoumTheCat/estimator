package org.example.estimator.api;

import jakarta.validation.constraints.NotBlank;

public record ActivateTaskRequest(
        @NotBlank String participantId,
        @NotBlank String taskId
) {
}
