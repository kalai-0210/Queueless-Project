package com.queueless.appointment.dto;

import com.queueless.appointment.entity.CustomerNotification;
import com.queueless.appointment.entity.NotificationType;

import java.time.LocalDateTime;

/**
 * Customer-facing in-app notification response DTO.
 */
public record CustomerNotificationResponse(
        Long id,
        Long appointmentId,
        String appointmentReference,
        Long tokenId,
        String tokenNumber,
        String serviceName,
        NotificationType type,
        String title,
        String message,
        Boolean isRead,
        LocalDateTime readAt,
        LocalDateTime createdAt
) {
    public static CustomerNotificationResponse from(CustomerNotification notification) {
        return new CustomerNotificationResponse(
                notification.getId(),
                notification.getAppointmentId(),
                notification.getAppointmentReference(),
                notification.getTokenId(),
                notification.getTokenNumber(),
                notification.getServiceName(),
                notification.getType(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getIsRead(),
                notification.getReadAt(),
                notification.getCreatedAt()
        );
    }
}
