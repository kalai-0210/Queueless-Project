package com.queueless.appointment.dto;

import com.queueless.appointment.entity.AppointmentStatus;
import com.queueless.appointment.entity.TokenStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Privacy-safe live queue view for an authenticated customer's own appointment token.
 */
public record CustomerQueueStatusResponse(
        Long appointmentId,
        String appointmentReference,
        Long serviceId,
        String serviceName,
        Integer serviceDurationMinutes,
        LocalDate appointmentDate,
        LocalTime preferredTime,
        AppointmentStatus appointmentStatus,
        Long tokenId,
        String tokenNumber,
        TokenStatus tokenStatus,
        long waitingTokensAhead,
        long totalWaitingTokens,
        String currentlyServingTokenNumber,
        LocalDateTime checkedAt,
        Long estimatedWaitingMinutes,
        String estimatedWaitingText,
        Integer averageServiceDurationMinutes,
        long confirmedWaitingAhead,
        String currentCounterStatus,
        boolean estimationAvailable,
        String estimationMessage
) {
}
