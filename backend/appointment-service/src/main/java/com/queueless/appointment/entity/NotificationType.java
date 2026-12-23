package com.queueless.appointment.entity;

/**
 * In-app customer notification event types triggered by appointment and token lifecycle transitions.
 */
public enum NotificationType {
    TOKEN_CALLED,
    TOKEN_SERVING,
    APPOINTMENT_COMPLETED,
    APPOINTMENT_CANCELLED
}
