package com.queueless.appointment.repository;

import com.queueless.appointment.entity.QueueCounter;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

public interface QueueCounterRepository extends JpaRepository<QueueCounter, Long> {

    boolean existsByServiceIdAndAppointmentDate(Long serviceId, LocalDate appointmentDate);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT qc FROM QueueCounter qc
            WHERE qc.service.id = :serviceId
              AND qc.appointmentDate = :appointmentDate
            """)
    Optional<QueueCounter> findByServiceIdAndAppointmentDateForUpdate(
            @Param("serviceId") Long serviceId,
            @Param("appointmentDate") LocalDate appointmentDate
    );
}
