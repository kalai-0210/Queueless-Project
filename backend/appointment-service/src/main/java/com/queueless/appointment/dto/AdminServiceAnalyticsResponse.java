package com.queueless.appointment.dto;

/**
 * Per-service appointment and token performance statistics.
 */
public record AdminServiceAnalyticsResponse(
        Long serviceId,
        String serviceName,
        Boolean isActive,
        long totalAppointments,
        long completedAppointments,
        long cancelledAppointments,
        long totalTokens
) {
}
