package org.example.estimator.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record JoinRequest(
        @NotBlank @Size(max = 32) String nickname
) {
}
