package com.queueless.appointment.dto;

import com.queueless.appointment.entity.TokenStatus;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload for transitioning an individual token's queue status.
 */
public record UpdateTokenStatusRequest(
        @NotNull(message = "Token status is required")
        TokenStatus status
) {
}
