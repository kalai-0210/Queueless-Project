package com.queueless.appointment.entity;

/**
 * Queue lifecycle statuses for a generated appointment token.
 * Kept logically separate from {@link AppointmentStatus}.
 */
public enum TokenStatus {
    WAITING,
    CALLED,
    SERVING,
    COMPLETED,
    CANCELLED
}
