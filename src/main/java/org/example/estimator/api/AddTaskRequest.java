package org.example.estimator.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AddTaskRequest(
        @NotBlank String participantId,
        @NotBlank @Size(max = 120) String title,
        @Size(max = 2000) String description
) {
}
