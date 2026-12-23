package com.queueless.appointment.dto;

import com.queueless.appointment.entity.Appointment;
import com.queueless.appointment.entity.AppointmentStatus;
import com.queueless.appointment.entity.QueueToken;
import com.queueless.appointment.entity.TokenStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Response DTO representing an appointment, its linked service summary, and optional queue token.
 */
public record AppointmentResponse(
        Long id,
        String appointmentReference,
        Long customerId,
        Long serviceId,
        String serviceName,
        Integer serviceDurationMinutes,
        LocalDate appointmentDate,
        LocalTime preferredTime,
        AppointmentStatus status,
        String purpose,
        String tokenNumber,
        TokenStatus tokenStatus,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static AppointmentResponse from(Appointment appointment) {
        QueueToken token = appointment.getQueueToken();
        return new AppointmentResponse(
                appointment.getId(),
                appointment.getAppointmentReference(),
                appointment.getCustomerId(),
                appointment.getService().getId(),
                appointment.getService().getName(),
                appointment.getService().getDurationMinutes(),
                appointment.getAppointmentDate(),
                appointment.getPreferredTime(),
                appointment.getStatus(),
                appointment.getPurpose(),
                token != null ? token.getTokenNumber() : null,
                token != null ? token.getStatus() : null,
                appointment.getCreatedAt(),
                appointment.getUpdatedAt()
        );
    }
}
