package com.queueless.appointment.service;

import com.queueless.appointment.dto.QueueTokenResponse;
import com.queueless.appointment.dto.StaffQueueOverviewResponse;
import com.queueless.appointment.entity.Appointment;
import com.queueless.appointment.entity.AppointmentStatus;
import com.queueless.appointment.entity.QueueCounter;
import com.queueless.appointment.entity.QueueToken;
import com.queueless.appointment.entity.ServiceOffering;
import com.queueless.appointment.entity.TokenStatus;
import com.queueless.appointment.exception.InvalidAppointmentException;
import com.queueless.appointment.exception.QueueConflictException;
import com.queueless.appointment.exception.ResourceNotFoundException;
import com.queueless.appointment.repository.AppointmentRepository;
import com.queueless.appointment.repository.QueueCounterRepository;
import com.queueless.appointment.repository.QueueTokenRepository;
import com.queueless.appointment.repository.ServiceOfferingRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Handles concurrency-safe staff live queue operations (listing, Call Next Token, and token transitions).
 */
@Service
public class StaffQueueService {

    private static final List<TokenStatus> ACTIVE_COUNTER_STATUSES = List.of(
            TokenStatus.CALLED,
            TokenStatus.SERVING
    );
    private static final String COUNTER_BUSY_MESSAGE =
            "Another customer is already being served or has been called for this service and date.";

    private final QueueTokenRepository queueTokenRepository;
    private final QueueCounterRepository queueCounterRepository;
    private final QueueCounterCoordinator queueCounterCoordinator;
    private final ServiceOfferingRepository serviceRepository;
    private final AppointmentRepository appointmentRepository;
    private final NotificationService notificationService;

    public StaffQueueService(
            QueueTokenRepository queueTokenRepository,
            QueueCounterRepository queueCounterRepository,
            QueueCounterCoordinator queueCounterCoordinator,
            ServiceOfferingRepository serviceRepository,
            AppointmentRepository appointmentRepository,
            NotificationService notificationService
    ) {
        this.queueTokenRepository = queueTokenRepository;
        this.queueCounterRepository = queueCounterRepository;
        this.queueCounterCoordinator = queueCounterCoordinator;
        this.serviceRepository = serviceRepository;
        this.appointmentRepository = appointmentRepository;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public StaffQueueOverviewResponse getQueueOverview(Long serviceId, LocalDate date) {
        ServiceOffering service = serviceRepository.findById(serviceId)
                .orElseThrow(() -> new ResourceNotFoundException("Service not found with id: " + serviceId));

        List<QueueTokenResponse> allTokens = queueTokenRepository
                .findByServiceIdAndAppointmentDateOrderBySequenceNumberAsc(serviceId, date)
                .stream()
                .map(QueueTokenResponse::from)
                .toList();

        List<QueueTokenResponse> waiting = allTokens.stream()
                .filter(token -> token.status() == TokenStatus.WAITING
                        && token.appointmentStatus() == AppointmentStatus.CONFIRMED)
                .toList();
        List<QueueTokenResponse> pendingConfirmation = allTokens.stream()
                .filter(token -> token.status() == TokenStatus.WAITING
                        && token.appointmentStatus() == AppointmentStatus.BOOKED)
                .toList();
        List<QueueTokenResponse> called = filterByStatus(allTokens, TokenStatus.CALLED);
        List<QueueTokenResponse> serving = filterByStatus(allTokens, TokenStatus.SERVING);
        List<QueueTokenResponse> completed = filterByStatus(allTokens, TokenStatus.COMPLETED);
        List<QueueTokenResponse> cancelled = filterByStatus(allTokens, TokenStatus.CANCELLED);

        QueueTokenResponse currentServing = serving.isEmpty() ? null : serving.get(0);

        return new StaffQueueOverviewResponse(
                service.getId(),
                service.getName(),
                date,
                currentServing,
                waiting,
                pendingConfirmation,
                called,
                serving,
                completed,
                cancelled,
                allTokens
        );
    }

    @Transactional(readOnly = true)
    public List<QueueTokenResponse> getCurrentServingTokens(LocalDate date) {
        return queueTokenRepository
                .findByAppointmentDateAndStatusOrderByServiceIdAscSequenceNumberAsc(date, TokenStatus.SERVING)
                .stream()
                .map(QueueTokenResponse::from)
                .toList();
    }

    @Transactional
    public QueueTokenResponse callNextToken(Long serviceId, LocalDate date) {
        // Serialize Call Next operations strictly per (serviceId, date) without blocking other services or dates
        acquireServiceDateCounterLock(serviceId, date);

        List<QueueToken> activeTokens = queueTokenRepository.findActiveCounterTokensForUpdate(
                serviceId, date, ACTIVE_COUNTER_STATUSES
        );
        if (!activeTokens.isEmpty()) {
            throw new QueueConflictException(COUNTER_BUSY_MESSAGE);
        }

        List<QueueToken> waitingTokens = queueTokenRepository.findEligibleWaitingTokensForUpdate(serviceId, date);
        if (waitingTokens.isEmpty()) {
            throw new InvalidAppointmentException(
                    "No confirmed waiting appointments are available in the queue for this service and date"
            );
        }

        QueueToken nextToken = waitingTokens.get(0);
        nextToken.setStatus(TokenStatus.CALLED);
        if (nextToken.getCalledAt() == null) {
            nextToken.setCalledAt(LocalDateTime.now());
        }
        QueueToken saved = queueTokenRepository.save(nextToken);
        notificationService.notifyTokenCalled(saved);
        return QueueTokenResponse.from(saved);
    }

    @Transactional
    public QueueTokenResponse updateTokenStatus(Long tokenId, TokenStatus targetStatus) {
        List<Object[]> coords = queueTokenRepository.findServiceAndDateByTokenId(tokenId);
        if (coords.isEmpty()) {
            throw new ResourceNotFoundException("Queue token not found with id: " + tokenId);
        }
        Long serviceId = (Long) coords.get(0)[0];
        LocalDate appointmentDate = (LocalDate) coords.get(0)[1];

        // Lock counter first, then token row, keeping a single lock acquisition order across queue write paths
        acquireServiceDateCounterLock(serviceId, appointmentDate);

        QueueToken token = queueTokenRepository.findByIdForUpdate(tokenId)
                .orElseThrow(() -> new ResourceNotFoundException("Queue token not found with id: " + tokenId));

        validateTokenTransition(token.getStatus(), targetStatus);

        if (targetStatus == TokenStatus.CALLED || targetStatus == TokenStatus.SERVING) {
            boolean otherActiveExists = queueTokenRepository
                    .findActiveCounterTokensForUpdate(serviceId, appointmentDate, ACTIVE_COUNTER_STATUSES)
                    .stream()
                    .anyMatch(active -> !active.getId().equals(tokenId));
            if (otherActiveExists) {
                throw new QueueConflictException(COUNTER_BUSY_MESSAGE);
            }
        }

        Appointment appointment = token.getAppointment();
        if (targetStatus == TokenStatus.CANCELLED) {
            if (appointment.getStatus() == AppointmentStatus.COMPLETED) {
                throw new InvalidAppointmentException("Cannot cancel a token whose appointment is already completed");
            }
            if (appointment.getStatus() != AppointmentStatus.CANCELLED) {
                appointment.setStatus(AppointmentStatus.CANCELLED);
                appointmentRepository.save(appointment);
            }
        } else if (targetStatus == TokenStatus.COMPLETED) {
            if (appointment.getStatus() == AppointmentStatus.CANCELLED) {
                throw new InvalidAppointmentException("Cannot complete a token whose appointment is already cancelled");
            }
            if (appointment.getStatus() != AppointmentStatus.COMPLETED) {
                appointment.setStatus(AppointmentStatus.COMPLETED);
                appointmentRepository.save(appointment);
            }
        }

        token.setStatus(targetStatus);
        LocalDateTime now = LocalDateTime.now();
        if (targetStatus == TokenStatus.SERVING && token.getServingStartedAt() == null) {
            token.setServingStartedAt(now);
        } else if (targetStatus == TokenStatus.COMPLETED && token.getCompletedAt() == null) {
            token.setCompletedAt(now);
        }
        QueueToken saved = queueTokenRepository.save(token);

        if (targetStatus == TokenStatus.SERVING) {
            notificationService.notifyTokenServing(saved);
        } else if (targetStatus == TokenStatus.COMPLETED) {
            notificationService.notifyAppointmentCompleted(saved.getAppointment(), saved);
        } else if (targetStatus == TokenStatus.CANCELLED) {
            notificationService.notifyAppointmentCancelled(saved.getAppointment(), saved);
        }

        return QueueTokenResponse.from(saved);
    }

    private void acquireServiceDateCounterLock(Long serviceId, LocalDate date) {
        if (!serviceRepository.existsById(serviceId)) {
            throw new ResourceNotFoundException("Service not found with id: " + serviceId);
        }

        // Check with a non-locking SELECT BEFORE calling REQUIRES_NEW so the outer transaction
        // never holds an InnoDB FOR UPDATE gap lock across the inner INSERT transaction.
        if (!queueCounterRepository.existsByServiceIdAndAppointmentDate(serviceId, date)) {
            try {
                queueCounterCoordinator.createCounterIfAbsent(serviceId, date);
            } catch (DataIntegrityViolationException ignored) {
                // Another concurrent transaction initialized the (serviceId, date) coordination row first
            }
        }

        queueCounterRepository.findByServiceIdAndAppointmentDateForUpdate(serviceId, date)
                .orElseThrow(() -> new ResourceNotFoundException("Service not found with id: " + serviceId));
    }

    private List<QueueTokenResponse> filterByStatus(List<QueueTokenResponse> tokens, TokenStatus status) {
        return tokens.stream()
                .filter(t -> t.status() == status)
                .toList();
    }

    private void validateTokenTransition(TokenStatus current, TokenStatus target) {
        if (current == TokenStatus.COMPLETED) {
            throw new InvalidAppointmentException("Completed tokens cannot return to the active queue or be modified");
        }
        if (current == TokenStatus.CANCELLED) {
            throw new InvalidAppointmentException("Cancelled tokens cannot return to the active queue or be modified");
        }
        if (current == target) {
            throw new InvalidAppointmentException("Token is already in status " + target);
        }

        if (target == TokenStatus.CANCELLED) {
            return;
        }

        if (current == TokenStatus.WAITING) {
            throw new InvalidAppointmentException("Waiting tokens must be called using Call Next Token before serving");
        }
        if (current == TokenStatus.CALLED && target != TokenStatus.SERVING) {
            throw new InvalidAppointmentException("Called tokens can only transition to SERVING or CANCELLED");
        }
        if (current == TokenStatus.SERVING && target != TokenStatus.COMPLETED) {
            throw new InvalidAppointmentException("Serving tokens can only transition to COMPLETED or CANCELLED");
        }
    }
}
