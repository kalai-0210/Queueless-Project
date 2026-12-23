package com.queueless.appointment.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Aggregate live queue summary returned to administrators for a selected date (and optional service filter).
 */
public record AdminQueueSummaryResponse(
        LocalDate date,
        Long serviceId,
        long totalWaiting,
        long totalCalled,
        long totalServing,
        long totalCompleted,
        long totalCancelled,
        long totalTokens,
        List<AdminServiceQueueSummary> services
) {
}
