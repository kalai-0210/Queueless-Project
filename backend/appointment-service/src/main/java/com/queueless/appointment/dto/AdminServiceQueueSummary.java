package com.queueless.appointment.dto;

import java.util.List;

/**
 * Per-service token count breakdown and active token numbers for Admin Live Queue Monitoring.
 */
public record AdminServiceQueueSummary(
        Long serviceId,
        String serviceName,
        Integer durationMinutes,
        Boolean isActive,
        long waitingCount,
        long calledCount,
        long servingCount,
        long completedCount,
        long cancelledCount,
        long totalTokens,
        List<String> currentServingTokenNumbers,
        List<String> calledTokenNumbers,
        List<String> waitingTokenNumbers
) {
}
