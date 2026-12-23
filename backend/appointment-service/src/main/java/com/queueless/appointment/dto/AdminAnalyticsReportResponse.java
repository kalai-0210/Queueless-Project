package com.queueless.appointment.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Consolidated Admin Analytics & Reports payload for a consistent date range and optional service filter.
 */
public record AdminAnalyticsReportResponse(
        LocalDate startDate,
        LocalDate endDate,
        Long serviceId,
        String serviceName,
        AdminAnalyticsSummaryResponse summary,
        AdminTokenAnalyticsResponse tokenStats,
        List<AdminServiceAnalyticsResponse> serviceStats,
        List<AdminDailyAnalyticsResponse> dailyStats
) {
}
