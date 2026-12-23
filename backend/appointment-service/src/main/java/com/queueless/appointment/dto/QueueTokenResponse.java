package com.queueless.appointment.dto;

import com.queueless.appointment.entity.AppointmentStatus;
import com.queueless.appointment.entity.QueueToken;
import com.queueless.appointment.entity.TokenStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Queue token view returned to Staff Live Queue endpoints.
 */
public record QueueTokenResponse(
        Long id,
        Long appointmentId,
        String appointmentReference,
        Long customerId,
        Long serviceId,
        String serviceName,
        LocalDate appointmentDate,
        LocalTime preferredTime,
        AppointmentStatus appointmentStatus,
        Integer sequenceNumber,
        String tokenNumber,
        TokenStatus status,
        LocalDateTime updatedAt
) {
    public static QueueTokenResponse from(QueueToken token) {
        return new QueueTokenResponse(
                token.getId(),
                token.getAppointment().getId(),
                token.getAppointment().getAppointmentReference(),
                token.getAppointment().getCustomerId(),
                token.getService().getId(),
                token.getService().getName(),
                token.getAppointmentDate(),
                token.getAppointment().getPreferredTime(),
                token.getAppointment().getStatus(),
                token.getSequenceNumber(),
                token.getTokenNumber(),
                token.getStatus(),
                token.getUpdatedAt()
        );
    }
}
