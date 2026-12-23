package com.queueless.appointment.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Request payload for activating or deactivating a service (ADMIN only).
 */
public record ServiceStatusRequest(
        @NotNull(message = "isActive flag is required")
        Boolean isActive
) {
}
