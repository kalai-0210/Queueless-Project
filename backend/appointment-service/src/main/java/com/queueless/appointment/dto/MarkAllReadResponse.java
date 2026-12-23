package com.queueless.appointment.dto;

/**
 * Response returned when marking all unread customer notifications as read.
 */
public record MarkAllReadResponse(int updatedCount) {
}
