package com.queueless.appointment.dto;

import com.queueless.appointment.entity.AppointmentStatus;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload for staff/admin appointment status updates.
 */
public record UpdateAppointmentStatusRequest(
        @NotNull(message = "Appointment status is required")
        AppointmentStatus status
) {
}
