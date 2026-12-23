package com.queueless.appointment.repository;

import com.queueless.appointment.entity.CustomerNotification;
import com.queueless.appointment.entity.NotificationType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface CustomerNotificationRepository extends JpaRepository<CustomerNotification, Long> {

    boolean existsByAppointmentIdAndType(Long appointmentId, NotificationType type);

    List<CustomerNotification> findByCustomerIdOrderByCreatedAtDescIdDesc(Long customerId);

    List<CustomerNotification> findByCustomerIdAndIsReadFalseOrderByCreatedAtDescIdDesc(Long customerId);

    long countByCustomerIdAndIsReadFalse(Long customerId);

    @Modifying
    @Query("""
            UPDATE CustomerNotification n
            SET n.isRead = true,
                n.readAt = :readAt
            WHERE n.customerId = :customerId
              AND n.isRead = false
            """)
    int markAllAsReadForCustomer(
            @Param("customerId") Long customerId,
            @Param("readAt") LocalDateTime readAt
    );
}
