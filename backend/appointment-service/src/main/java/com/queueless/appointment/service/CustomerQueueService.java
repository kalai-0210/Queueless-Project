package com.queueless.appointment.service;

import com.queueless.appointment.dto.CustomerQueueStatusResponse;
import com.queueless.appointment.entity.Appointment;
import com.queueless.appointment.entity.AppointmentStatus;
import com.queueless.appointment.entity.QueueToken;
import com.queueless.appointment.entity.ServiceOffering;
import com.queueless.appointment.entity.TokenStatus;
import com.queueless.appointment.exception.ResourceNotFoundException;
import com.queueless.appointment.repository.AppointmentRepository;
import com.queueless.appointment.repository.QueueTokenRepository;
import com.queueless.appointment.security.AuthenticatedUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Provides authenticated customers with live queue position, counter state, and estimated
 * waiting time for their own appointments without exposing other customers' personal details.
 */
@Service
public class CustomerQueueService {

    private static final List<TokenStatus> ACTIVE_TOKEN_STATUSES = List.of(
            TokenStatus.WAITING,
            TokenStatus.CALLED,
            TokenStatus.SERVING
    );

    private static final List<TokenStatus> COUNTER_ACTIVE_STATUSES = List.of(
            TokenStatus.CALLED,
            TokenStatus.SERVING
    );

    private static final int MAX_HISTORICAL_SAMPLES = 50;

    private final QueueTokenRepository queueTokenRepository;
    private final AppointmentRepository appointmentRepository;
    private final int minHistoricalSamples;
    private final int defaultServiceDurationMinutes;

    public CustomerQueueService(
            QueueTokenRepository queueTokenRepository,
            AppointmentRepository appointmentRepository
    ) {
        this(queueTokenRepository, appointmentRepository, 3, 15);
    }

    @Autowired
    public CustomerQueueService(
            QueueTokenRepository queueTokenRepository,
            AppointmentRepository appointmentRepository,
            @Value("${app.ewt.min-historical-samples:3}") int minHistoricalSamples,
            @Value("${app.ewt.default-service-duration-minutes:15}") int defaultServiceDurationMinutes
    ) {
        this.queueTokenRepository = queueTokenRepository;
        this.appointmentRepository = appointmentRepository;
        this.minHistoricalSamples = Math.max(1, minHistoricalSamples);
        this.defaultServiceDurationMinutes = Math.max(1, defaultServiceDurationMinutes);
    }

    @Transactional(readOnly = true)
    public List<CustomerQueueStatusResponse> getMyActiveQueueStatuses(Long customerId) {
        List<QueueToken> activeTokens = queueTokenRepository.findActiveCustomerTokens(
                customerId,
                ACTIVE_TOKEN_STATUSES
        );
        return activeTokens.stream()
                .map(this::buildQueueStatusResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public CustomerQueueStatusResponse getAppointmentQueueStatus(Long appointmentId, AuthenticatedUser currentUser) {
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Appointment not found with id: " + appointmentId
                ));

        if (!appointment.getCustomerId().equals(currentUser.userId())) {
            throw new AccessDeniedException("You are not authorized to view queue details for this appointment");
        }

        QueueToken token = queueTokenRepository.findDetailedByAppointmentId(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No queue token exists for appointment id: " + appointmentId
                ));

        return buildQueueStatusResponse(token);
    }

    private CustomerQueueStatusResponse buildQueueStatusResponse(QueueToken token) {
        Appointment appointment = token.getAppointment();
        ServiceOffering service = token.getService();
        Long serviceId = service.getId();
        LocalDate date = token.getAppointmentDate();
        LocalDateTime now = LocalDateTime.now();

        long waitingAhead = 0L;
        long confirmedWaitingAhead = 0L;
        if (token.getStatus() == TokenStatus.WAITING
                && appointment.getStatus() != AppointmentStatus.CANCELLED
                && appointment.getStatus() != AppointmentStatus.COMPLETED) {
            waitingAhead = queueTokenRepository.countWaitingTokensAhead(
                    serviceId,
                    date,
                    token.getSequenceNumber()
            );
            confirmedWaitingAhead = queueTokenRepository.countConfirmedWaitingTokensAhead(
                    serviceId,
                    date,
                    token.getSequenceNumber()
            );
        }

        long totalWaiting = queueTokenRepository.countTotalWaitingTokens(serviceId, date);

        List<QueueToken> activeCounterTokens = queueTokenRepository.findActiveCounterTokens(
                serviceId,
                date,
                COUNTER_ACTIVE_STATUSES
        );
        QueueToken servingToken = activeCounterTokens.stream()
                .filter(t -> t.getStatus() == TokenStatus.SERVING)
                .findFirst()
                .orElse(null);
        QueueToken calledToken = activeCounterTokens.stream()
                .filter(t -> t.getStatus() == TokenStatus.CALLED)
                .findFirst()
                .orElse(null);

        String currentCounterStatus = servingToken != null
                ? "SERVING"
                : (calledToken != null ? "CALLED" : "IDLE");
        String currentlyServingTokenNumber = servingToken != null ? servingToken.getTokenNumber() : null;

        DurationEstimate durationEstimate = resolveAverageServiceDuration(service);
        int avgDurationMinutes = durationEstimate.minutes();

        WaitTimeEvaluation waitTime = evaluateEstimatedWaitTime(
                appointment.getStatus(),
                token.getStatus(),
                currentCounterStatus,
                servingToken,
                confirmedWaitingAhead,
                avgDurationMinutes,
                durationEstimate.fromHistory(),
                now
        );

        return new CustomerQueueStatusResponse(
                appointment.getId(),
                appointment.getAppointmentReference(),
                serviceId,
                service.getName(),
                service.getDurationMinutes(),
                date,
                appointment.getPreferredTime(),
                appointment.getStatus(),
                token.getId(),
                token.getTokenNumber(),
                token.getStatus(),
                waitingAhead,
                totalWaiting,
                currentlyServingTokenNumber,
                now,
                waitTime.estimatedWaitingMinutes(),
                waitTime.estimatedWaitingText(),
                avgDurationMinutes,
                confirmedWaitingAhead,
                currentCounterStatus,
                waitTime.estimationAvailable(),
                waitTime.estimationMessage()
        );
    }

    private DurationEstimate resolveAverageServiceDuration(ServiceOffering service) {
        List<Long> validDurationsSeconds = queueTokenRepository.findCompletedTokensWithTimestamps(service.getId())
                .stream()
                .filter(t -> t.getServingStartedAt() != null && t.getCompletedAt() != null)
                .filter(t -> !t.getCompletedAt().isBefore(t.getServingStartedAt()))
                .limit(MAX_HISTORICAL_SAMPLES)
                .map(t -> Duration.between(t.getServingStartedAt(), t.getCompletedAt()).toSeconds())
                .toList();

        if (validDurationsSeconds.size() >= minHistoricalSamples) {
            double avgSeconds = validDurationsSeconds.stream()
                    .mapToLong(Long::longValue)
                    .average()
                    .orElse(0.0);
            int avgMinutes = (int) Math.max(1L, Math.round(avgSeconds / 60.0));
            return new DurationEstimate(avgMinutes, true);
        }

        Integer configured = service.getDurationMinutes();
        int fallbackMinutes = (configured != null && configured > 0)
                ? configured
                : defaultServiceDurationMinutes;
        return new DurationEstimate(fallbackMinutes, false);
    }

    private WaitTimeEvaluation evaluateEstimatedWaitTime(
            AppointmentStatus appointmentStatus,
            TokenStatus tokenStatus,
            String currentCounterStatus,
            QueueToken servingToken,
            long confirmedWaitingAhead,
            int avgDurationMinutes,
            boolean fromHistory,
            LocalDateTime now
    ) {
        if (appointmentStatus == AppointmentStatus.CANCELLED || tokenStatus == TokenStatus.CANCELLED) {
            return new WaitTimeEvaluation(
                    null,
                    "Cancelled",
                    false,
                    "This appointment has been cancelled and is no longer waiting in the queue."
            );
        }
        if (appointmentStatus == AppointmentStatus.COMPLETED || tokenStatus == TokenStatus.COMPLETED) {
            return new WaitTimeEvaluation(
                    null,
                    "Completed",
                    false,
                    "This appointment has already been completed."
            );
        }
        if (tokenStatus == TokenStatus.SERVING) {
            return new WaitTimeEvaluation(
                    0L,
                    "Currently being served",
                    true,
                    "Your token is currently being served at the counter."
            );
        }
        if (tokenStatus == TokenStatus.CALLED) {
            return new WaitTimeEvaluation(
                    0L,
                    "Proceed to counter",
                    true,
                    "Your token has been called. Please proceed to the service counter now."
            );
        }
        if (appointmentStatus == AppointmentStatus.BOOKED) {
            return new WaitTimeEvaluation(
                    null,
                    "Awaiting staff confirmation",
                    false,
                    "Waiting time cannot be reliably estimated until staff confirms your appointment."
            );
        }

        if (appointmentStatus != AppointmentStatus.CONFIRMED || tokenStatus != TokenStatus.WAITING) {
            return new WaitTimeEvaluation(
                    null,
                    "Estimate unavailable",
                    false,
                    "Insufficient queue state details to calculate an estimated wait time."
            );
        }

        long remainingCurrentServiceMinutes = 0L;
        if ("SERVING".equals(currentCounterStatus)) {
            remainingCurrentServiceMinutes = computeRemainingServingMinutes(servingToken, avgDurationMinutes, now);
        } else if ("CALLED".equals(currentCounterStatus)) {
            remainingCurrentServiceMinutes = avgDurationMinutes;
        }

        long totalEstimatedMinutes = Math.max(
                0L,
                remainingCurrentServiceMinutes + (confirmedWaitingAhead * avgDurationMinutes)
        );

        String waitingText;
        if (totalEstimatedMinutes == 0L) {
            waitingText = "Less than 1 minute (Up next)";
        } else if (totalEstimatedMinutes == 1L) {
            waitingText = "Approximately 1 minute";
        } else {
            waitingText = "Approximately " + totalEstimatedMinutes + " minutes";
        }

        String basisNote = fromHistory
                ? "Based on historical service average (~" + avgDurationMinutes + " min/customer)"
                : "Based on configured service duration (~" + avgDurationMinutes + " min/customer; limited historical samples)";

        String message = "Estimate only — " + basisNote + ". Actual wait time may vary.";

        return new WaitTimeEvaluation(totalEstimatedMinutes, waitingText, true, message);
    }

    private long computeRemainingServingMinutes(
            QueueToken servingToken,
            int avgDurationMinutes,
            LocalDateTime now
    ) {
        if (servingToken == null || servingToken.getServingStartedAt() == null) {
            return avgDurationMinutes;
        }
        LocalDateTime startedAt = servingToken.getServingStartedAt();
        if (startedAt.isAfter(now)) {
            return avgDurationMinutes;
        }
        long elapsedMinutes = Math.max(0L, Math.round(Duration.between(startedAt, now).toSeconds() / 60.0));
        return Math.max(0L, avgDurationMinutes - elapsedMinutes);
    }

    private record DurationEstimate(int minutes, boolean fromHistory) {
    }

    private record WaitTimeEvaluation(
            Long estimatedWaitingMinutes,
            String estimatedWaitingText,
            boolean estimationAvailable,
            String estimationMessage
    ) {
    }
}
