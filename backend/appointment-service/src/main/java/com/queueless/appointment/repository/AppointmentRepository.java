package com.queueless.appointment.repository;

import com.queueless.appointment.entity.Appointment;
import com.queueless.appointment.entity.AppointmentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    boolean existsByAppointmentReference(String appointmentReference);

    @EntityGraph(attributePaths = {"service", "queueToken"})
    Optional<Appointment> findWithServiceById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"service", "queueToken"})
    @Query("SELECT a FROM Appointment a WHERE a.id = :id")
    Optional<Appointment> findWithServiceByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = {"service", "queueToken"})
    List<Appointment> findByCustomerIdOrderByAppointmentDateAscPreferredTimeAsc(Long customerId);

    @EntityGraph(attributePaths = {"service", "queueToken"})
    List<Appointment> findByCustomerIdAndStatusOrderByAppointmentDateAscPreferredTimeAsc(
            Long customerId,
            AppointmentStatus status
    );

    @EntityGraph(attributePaths = {"service", "queueToken"})
    List<Appointment> findAllByOrderByAppointmentDateAscPreferredTimeAsc();

    @EntityGraph(attributePaths = {"service", "queueToken"})
    List<Appointment> findByAppointmentDateOrderByAppointmentDateAscPreferredTimeAsc(LocalDate appointmentDate);

    @EntityGraph(attributePaths = {"service", "queueToken"})
    List<Appointment> findByStatusOrderByAppointmentDateAscPreferredTimeAsc(AppointmentStatus status);

    @EntityGraph(attributePaths = {"service", "queueToken"})
    List<Appointment> findByAppointmentDateAndStatusOrderByAppointmentDateAscPreferredTimeAsc(
            LocalDate appointmentDate,
            AppointmentStatus status
    );

    @EntityGraph(attributePaths = {"service", "queueToken"})
    @Query("""
            SELECT a FROM Appointment a
            WHERE (:date IS NULL OR a.appointmentDate = :date)
              AND (:status IS NULL OR a.status = :status)
              AND (:serviceId IS NULL OR a.service.id = :serviceId)
            ORDER BY a.appointmentDate ASC, a.preferredTime ASC
            """)
    List<Appointment> findForStaffWithFilters(
            @Param("date") LocalDate date,
            @Param("status") AppointmentStatus status,
            @Param("serviceId") Long serviceId
    );

    @Query("""
            SELECT a.status, COUNT(a)
            FROM Appointment a
            WHERE a.appointmentDate >= :startDate
              AND a.appointmentDate <= :endDate
              AND (:serviceId IS NULL OR a.service.id = :serviceId)
            GROUP BY a.status
            """)
    List<Object[]> countAppointmentsByStatusInRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("serviceId") Long serviceId
    );

    @Query("""
            SELECT a.service.id, a.service.name, a.status, COUNT(a)
            FROM Appointment a
            WHERE a.appointmentDate >= :startDate
              AND a.appointmentDate <= :endDate
              AND (:serviceId IS NULL OR a.service.id = :serviceId)
            GROUP BY a.service.id, a.service.name, a.status
            """)
    List<Object[]> countAppointmentsByServiceAndStatusInRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("serviceId") Long serviceId
    );

    @Query("""
            SELECT a.appointmentDate, a.status, COUNT(a)
            FROM Appointment a
            WHERE a.appointmentDate >= :startDate
              AND a.appointmentDate <= :endDate
              AND (:serviceId IS NULL OR a.service.id = :serviceId)
            GROUP BY a.appointmentDate, a.status
            ORDER BY a.appointmentDate ASC
            """)
    List<Object[]> countDailyAppointmentsByStatusInRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("serviceId") Long serviceId
    );
}
