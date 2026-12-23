package com.queueless.appointment.repository;

import com.queueless.appointment.entity.QueueToken;
import com.queueless.appointment.entity.TokenStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface QueueTokenRepository extends JpaRepository<QueueToken, Long> {

    Optional<QueueToken> findByAppointmentId(Long appointmentId);

    @EntityGraph(attributePaths = {"appointment", "service"})
    @Query("SELECT t FROM QueueToken t WHERE t.appointment.id = :appointmentId")
    Optional<QueueToken> findDetailedByAppointmentId(@Param("appointmentId") Long appointmentId);

    @EntityGraph(attributePaths = {"appointment", "service"})
    @Query("""
            SELECT t FROM QueueToken t
            WHERE t.appointment.customerId = :customerId
              AND t.status IN :activeStatuses
              AND t.appointment.status NOT IN (
                  com.queueless.appointment.entity.AppointmentStatus.CANCELLED,
                  com.queueless.appointment.entity.AppointmentStatus.COMPLETED
              )
            ORDER BY t.appointmentDate ASC, t.appointment.preferredTime ASC, t.sequenceNumber ASC
            """)
    List<QueueToken> findActiveCustomerTokens(
            @Param("customerId") Long customerId,
            @Param("activeStatuses") List<TokenStatus> activeStatuses
    );

    @Query("""
            SELECT COUNT(t) FROM QueueToken t
            WHERE t.service.id = :serviceId
              AND t.appointmentDate = :appointmentDate
              AND t.status = com.queueless.appointment.entity.TokenStatus.WAITING
              AND t.appointment.status <> com.queueless.appointment.entity.AppointmentStatus.CANCELLED
              AND t.sequenceNumber < :sequenceNumber
            """)
    long countWaitingTokensAhead(
            @Param("serviceId") Long serviceId,
            @Param("appointmentDate") LocalDate appointmentDate,
            @Param("sequenceNumber") Integer sequenceNumber
    );

    @Query("""
            SELECT COUNT(t) FROM QueueToken t
            WHERE t.service.id = :serviceId
              AND t.appointmentDate = :appointmentDate
              AND t.status = com.queueless.appointment.entity.TokenStatus.WAITING
              AND t.appointment.status = com.queueless.appointment.entity.AppointmentStatus.CONFIRMED
              AND t.sequenceNumber < :sequenceNumber
            """)
    long countConfirmedWaitingTokensAhead(
            @Param("serviceId") Long serviceId,
            @Param("appointmentDate") LocalDate appointmentDate,
            @Param("sequenceNumber") Integer sequenceNumber
    );

    @Query("""
            SELECT COUNT(t) FROM QueueToken t
            WHERE t.service.id = :serviceId
              AND t.appointmentDate = :appointmentDate
              AND t.status = com.queueless.appointment.entity.TokenStatus.WAITING
              AND t.appointment.status <> com.queueless.appointment.entity.AppointmentStatus.CANCELLED
            """)
    long countTotalWaitingTokens(
            @Param("serviceId") Long serviceId,
            @Param("appointmentDate") LocalDate appointmentDate
    );

    @Query("""
            SELECT t.tokenNumber FROM QueueToken t
            WHERE t.service.id = :serviceId
              AND t.appointmentDate = :appointmentDate
              AND t.status = com.queueless.appointment.entity.TokenStatus.SERVING
              AND t.appointment.status <> com.queueless.appointment.entity.AppointmentStatus.CANCELLED
            ORDER BY t.sequenceNumber ASC
            """)
    List<String> findCurrentlyServingTokenNumbers(
            @Param("serviceId") Long serviceId,
            @Param("appointmentDate") LocalDate appointmentDate
    );

    @Query("""
            SELECT t FROM QueueToken t
            WHERE t.service.id = :serviceId
              AND t.appointmentDate = :appointmentDate
              AND t.status IN :activeStatuses
              AND t.appointment.status <> com.queueless.appointment.entity.AppointmentStatus.CANCELLED
            ORDER BY t.sequenceNumber ASC
            """)
    List<QueueToken> findActiveCounterTokens(
            @Param("serviceId") Long serviceId,
            @Param("appointmentDate") LocalDate appointmentDate,
            @Param("activeStatuses") List<TokenStatus> activeStatuses
    );

    @Query("""
            SELECT t FROM QueueToken t
            WHERE t.service.id = :serviceId
              AND t.status = com.queueless.appointment.entity.TokenStatus.COMPLETED
              AND t.appointment.status <> com.queueless.appointment.entity.AppointmentStatus.CANCELLED
              AND t.servingStartedAt IS NOT NULL
              AND t.completedAt IS NOT NULL
            ORDER BY t.completedAt DESC, t.id DESC
            """)
    List<QueueToken> findCompletedTokensWithTimestamps(@Param("serviceId") Long serviceId);

    @Query("""
            SELECT COALESCE(MAX(t.sequenceNumber), 0)
            FROM QueueToken t
            WHERE t.service.id = :serviceId
              AND t.appointmentDate = :appointmentDate
            """)
    Integer findMaxSequenceNumber(
            @Param("serviceId") Long serviceId,
            @Param("appointmentDate") LocalDate appointmentDate
    );

    @EntityGraph(attributePaths = {"appointment", "service"})
    List<QueueToken> findByServiceIdAndAppointmentDateOrderBySequenceNumberAsc(
            Long serviceId,
            LocalDate appointmentDate
    );

    @EntityGraph(attributePaths = {"appointment", "service"})
    List<QueueToken> findByAppointmentDateOrderByServiceIdAscSequenceNumberAsc(
            LocalDate appointmentDate
    );

    @EntityGraph(attributePaths = {"appointment", "service"})
    List<QueueToken> findByAppointmentDateAndStatusOrderByServiceIdAscSequenceNumberAsc(
            LocalDate appointmentDate,
            TokenStatus status
    );

    @Query("""
            SELECT t.appointmentDate, COUNT(t)
            FROM QueueToken t
            WHERE t.appointmentDate >= :startDate
              AND t.appointmentDate <= :endDate
              AND (:serviceId IS NULL OR t.service.id = :serviceId)
            GROUP BY t.appointmentDate
            ORDER BY t.appointmentDate ASC
            """)
    List<Object[]> countDailyTokensInRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("serviceId") Long serviceId
    );

    @Query("""
            SELECT t.status, COUNT(t)
            FROM QueueToken t
            WHERE t.appointmentDate >= :startDate
              AND t.appointmentDate <= :endDate
              AND (:serviceId IS NULL OR t.service.id = :serviceId)
            GROUP BY t.status
            """)
    List<Object[]> countTokensByStatusInRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("serviceId") Long serviceId
    );

    @Query("""
            SELECT t.service.id, COUNT(t)
            FROM QueueToken t
            WHERE t.appointmentDate >= :startDate
              AND t.appointmentDate <= :endDate
              AND (:serviceId IS NULL OR t.service.id = :serviceId)
            GROUP BY t.service.id
            """)
    List<Object[]> countTokensByServiceInRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("serviceId") Long serviceId
    );

    @Query("SELECT t.service.id, t.appointmentDate FROM QueueToken t WHERE t.id = :id")
    List<Object[]> findServiceAndDateByTokenId(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"appointment", "service"})
    @Query("SELECT t FROM QueueToken t WHERE t.id = :id")
    Optional<QueueToken> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"appointment", "service"})
    @Query("""
            SELECT t FROM QueueToken t
            WHERE t.service.id = :serviceId
              AND t.appointmentDate = :appointmentDate
              AND t.status IN :activeStatuses
            ORDER BY t.sequenceNumber ASC
            """)
    List<QueueToken> findActiveCounterTokensForUpdate(
            @Param("serviceId") Long serviceId,
            @Param("appointmentDate") LocalDate appointmentDate,
            @Param("activeStatuses") List<TokenStatus> activeStatuses
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"appointment", "service"})
    @Query("""
            SELECT t FROM QueueToken t
            WHERE t.service.id = :serviceId
              AND t.appointmentDate = :appointmentDate
              AND t.status = com.queueless.appointment.entity.TokenStatus.WAITING
              AND t.appointment.status = com.queueless.appointment.entity.AppointmentStatus.CONFIRMED
            ORDER BY t.sequenceNumber ASC
            """)
    List<QueueToken> findEligibleWaitingTokensForUpdate(
            @Param("serviceId") Long serviceId,
            @Param("appointmentDate") LocalDate appointmentDate
    );
}
