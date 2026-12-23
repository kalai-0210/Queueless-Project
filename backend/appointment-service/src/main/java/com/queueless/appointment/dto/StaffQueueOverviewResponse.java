package com.queueless.appointment.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Grouped view of all queue tokens for a specific service and date.
 */
public record StaffQueueOverviewResponse(
        Long serviceId,
        String serviceName,
        LocalDate date,
        QueueTokenResponse currentServing,
        List<QueueTokenResponse> waiting,
        List<QueueTokenResponse> pendingConfirmation,
        List<QueueTokenResponse> called,
        List<QueueTokenResponse> serving,
        List<QueueTokenResponse> completed,
        List<QueueTokenResponse> cancelled,
        List<QueueTokenResponse> allTokens
) {
}
