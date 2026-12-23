package com.queueless.appointment.dto;

import java.time.LocalDate;

/**
 * Daily appointment and token counts for a single date in the report range.
 */
public record AdminDailyAnalyticsResponse(
        LocalDate date,
        long totalAppointments,
        long bookedAppointments,
        long confirmedAppointments,
        long completedAppointments,
        long cancelledAppointments,
        long totalTokens
) {
}
