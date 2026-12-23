package com.queueless.appointment.dto;

/**
 * Overall appointment and token totals within the selected analytics filter scope.
 */
public record AdminAnalyticsSummaryResponse(
        long totalAppointments,
        long bookedAppointments,
        long confirmedAppointments,
        long completedAppointments,
        long cancelledAppointments,
        long totalTokens
) {
}
