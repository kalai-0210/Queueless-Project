package com.queueless.appointment.dto;

import com.queueless.appointment.entity.AppointmentStatus;
import com.queueless.appointment.entity.QueueToken;
import com.queueless.appointment.entity.TokenStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Privacy-safe token row DTO for Admin Live Queue Monitoring (excludes customer personal details).
 */
public record AdminQueueTokenResponse(
        Long tokenId,
        String tokenNumber,
        Integer sequenceNumber,
        TokenStatus status,
        Long serviceId,
        String serviceName,
        LocalDate appointmentDate,
        LocalTime preferredTime,
        AppointmentStatus appointmentStatus,
        LocalDateTime updatedAt
) {
    public static AdminQueueTokenResponse from(QueueToken token) {
        return new AdminQueueTokenResponse(
                token.getId(),
                token.getTokenNumber(),
                token.getSequenceNumber(),
                token.getStatus(),
                token.getService().getId(),
                token.getService().getName(),
                token.getAppointmentDate(),
                token.getAppointment().getPreferredTime(),
                token.getAppointment().getStatus(),
                token.getUpdatedAt()
        );
    }
}
