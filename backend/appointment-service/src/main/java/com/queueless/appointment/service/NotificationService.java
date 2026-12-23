package com.queueless.appointment.service;

import com.queueless.appointment.dto.CustomerNotificationResponse;
import com.queueless.appointment.dto.MarkAllReadResponse;
import com.queueless.appointment.dto.UnreadNotificationCountResponse;
import com.queueless.appointment.entity.Appointment;
import com.queueless.appointment.entity.CustomerNotification;
import com.queueless.appointment.entity.NotificationType;
import com.queueless.appointment.entity.QueueToken;
import com.queueless.appointment.exception.ResourceNotFoundException;
import com.queueless.appointment.repository.CustomerNotificationRepository;
import com.queueless.appointment.security.AuthenticatedUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Manages customer-only in-app notifications triggered transactionally by appointment and queue token state changes.
 */
@Service
public class NotificationService {

    private final CustomerNotificationRepository notificationRepository;

    public NotificationService(CustomerNotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Transactional
    public void notifyTokenCalled(QueueToken token) {
        Appointment appointment = token.getAppointment();
        String serviceName = token.getService().getName();
        String tokenNum = token.getTokenNumber();

        createNotificationIfNotDuplicate(
                appointment,
                token,
                NotificationType.TOKEN_CALLED,
                "Your token #" + tokenNum + " has been called",
                "Your token #" + tokenNum + " for " + serviceName + " ("
                        + appointment.getAppointmentReference() + ") has been called. Please proceed to the counter."
        );
    }

    @Transactional
    public void notifyTokenServing(QueueToken token) {
        Appointment appointment = token.getAppointment();
        String serviceName = token.getService().getName();
        String tokenNum = token.getTokenNumber();

        createNotificationIfNotDuplicate(
                appointment,
                token,
                NotificationType.TOKEN_SERVING,
                "Now serving token #" + tokenNum,
                "Your token #" + tokenNum + " for " + serviceName + " ("
                        + appointment.getAppointmentReference() + ") is currently being served."
        );
    }

    @Transactional
    public void notifyAppointmentCompleted(Appointment appointment, QueueToken token) {
        String serviceName = appointment.getService().getName();
        String tokenLabel = token != null ? " (Token #" + token.getTokenNumber() + ")" : "";

        createNotificationIfNotDuplicate(
                appointment,
                token,
                NotificationType.APPOINTMENT_COMPLETED,
                "Appointment completed",
                "Your appointment " + appointment.getAppointmentReference() + tokenLabel
                        + " for " + serviceName + " has been marked as completed."
        );
    }

    @Transactional
    public void notifyAppointmentCancelled(Appointment appointment, QueueToken token) {
        String serviceName = appointment.getService().getName();
        String tokenLabel = token != null ? " (Token #" + token.getTokenNumber() + ")" : "";

        createNotificationIfNotDuplicate(
                appointment,
                token,
                NotificationType.APPOINTMENT_CANCELLED,
                "Appointment cancelled",
                "Your appointment " + appointment.getAppointmentReference() + tokenLabel
                        + " for " + serviceName + " has been cancelled."
        );
    }

    @Transactional(readOnly = true)
    public List<CustomerNotificationResponse> getMyNotifications(Long customerId, boolean unreadOnly) {
        List<CustomerNotification> notifications = unreadOnly
                ? notificationRepository.findByCustomerIdAndIsReadFalseOrderByCreatedAtDescIdDesc(customerId)
                : notificationRepository.findByCustomerIdOrderByCreatedAtDescIdDesc(customerId);
        return notifications.stream()
                .map(CustomerNotificationResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public UnreadNotificationCountResponse getUnreadCount(Long customerId) {
        return new UnreadNotificationCountResponse(
                notificationRepository.countByCustomerIdAndIsReadFalse(customerId)
        );
    }

    @Transactional
    public CustomerNotificationResponse markAsRead(Long notificationId, AuthenticatedUser currentUser) {
        CustomerNotification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Notification not found with id: " + notificationId
                ));

        if (!notification.getCustomerId().equals(currentUser.userId())) {
            throw new AccessDeniedException("You are not authorized to update another customer's notification");
        }

        if (!Boolean.TRUE.equals(notification.getIsRead())) {
            notification.setIsRead(true);
            notification.setReadAt(LocalDateTime.now());
            notification = notificationRepository.save(notification);
        }

        return CustomerNotificationResponse.from(notification);
    }

    @Transactional
    public MarkAllReadResponse markAllAsRead(Long customerId) {
        int updated = notificationRepository.markAllAsReadForCustomer(customerId, LocalDateTime.now());
        return new MarkAllReadResponse(updated);
    }

    private void createNotificationIfNotDuplicate(
            Appointment appointment,
            QueueToken token,
            NotificationType type,
            String title,
            String message
    ) {
        if (notificationRepository.existsByAppointmentIdAndType(appointment.getId(), type)) {
            return;
        }

        CustomerNotification notification = new CustomerNotification();
        notification.setCustomerId(appointment.getCustomerId());
        notification.setAppointmentId(appointment.getId());
        notification.setAppointmentReference(appointment.getAppointmentReference());
        notification.setTokenId(token != null ? token.getId() : null);
        notification.setTokenNumber(token != null ? token.getTokenNumber() : null);
        notification.setServiceName(appointment.getService().getName());
        notification.setType(type);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setIsRead(false);

        notificationRepository.save(notification);
    }
}
