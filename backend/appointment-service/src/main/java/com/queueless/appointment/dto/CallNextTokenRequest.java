package com.queueless.appointment.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * Request payload for calling the next WAITING token in sequence.
 */
public record CallNextTokenRequest(
        @NotNull(message = "Service ID is required")
        Long serviceId,

        @NotNull(message = "Appointment date is required")
        LocalDate date
) {
}
