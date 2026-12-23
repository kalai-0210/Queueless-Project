package com.queueless.appointment.dto;

/**
 * Historical token status distribution within the selected analytics filter scope.
 */
public record AdminTokenAnalyticsResponse(
        long waitingTokens,
        long calledTokens,
        long servingTokens,
        long completedTokens,
        long cancelledTokens,
        long totalTokens
) {
}
