package com.queueless.appointment.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload for creating or updating a service offering (ADMIN only).
 */
public record ServiceRequest(
        @NotBlank(message = "Service name is required")
        @Size(min = 2, max = 120, message = "Service name must be between 2 and 120 characters")
        String name,

        @NotBlank(message = "Service description is required")
        @Size(min = 5, max = 500, message = "Description must be between 5 and 500 characters")
        String description,

        @NotNull(message = "Duration in minutes is required")
        @Min(value = 5, message = "Duration must be at least 5 minutes")
        @Max(value = 480, message = "Duration must not exceed 480 minutes")
        Integer durationMinutes
) {
}
