package com.queueless.appointment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Request payload for booking a new appointment.
 * Customer identity is always extracted from the verified JWT, never from the request body.
 */
public record CreateAppointmentRequest(
        @NotNull(message = "Service ID is required")
        Long serviceId,

        @NotNull(message = "Appointment date is required")
        LocalDate appointmentDate,

        @NotNull(message = "Preferred time is required")
        LocalTime preferredTime,

        @NotBlank(message = "Purpose is required")
        @Size(min = 3, max = 500, message = "Purpose must be between 3 and 500 characters")
        String purpose
) {
}
