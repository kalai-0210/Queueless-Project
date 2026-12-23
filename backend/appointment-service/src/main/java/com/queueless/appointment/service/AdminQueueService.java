package com.queueless.appointment.service;

import com.queueless.appointment.dto.AdminQueueSummaryResponse;
import com.queueless.appointment.dto.AdminQueueTokenResponse;
import com.queueless.appointment.dto.AdminServiceQueueSummary;
import com.queueless.appointment.entity.QueueToken;
import com.queueless.appointment.entity.ServiceOffering;
import com.queueless.appointment.entity.TokenStatus;
import com.queueless.appointment.exception.ResourceNotFoundException;
import com.queueless.appointment.repository.QueueTokenRepository;
import com.queueless.appointment.repository.ServiceOfferingRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Read-only monitoring service providing aggregate queue metrics and token views for administrators.
 */
@Service
public class AdminQueueService {

    private final QueueTokenRepository queueTokenRepository;
    private final ServiceOfferingRepository serviceRepository;

    public AdminQueueService(
            QueueTokenRepository queueTokenRepository,
            ServiceOfferingRepository serviceRepository
    ) {
        this.queueTokenRepository = queueTokenRepository;
        this.serviceRepository = serviceRepository;
    }

    @Transactional(readOnly = true)
    public AdminQueueSummaryResponse getQueueSummary(LocalDate date, Long serviceId) {
        List<ServiceOffering> targetServices = resolveTargetServices(serviceId);
        List<QueueToken> tokens = loadTokens(date, serviceId);

        Map<Long, List<QueueToken>> tokensByService = tokens.stream()
                .collect(Collectors.groupingBy(t -> t.getService().getId()));

        List<AdminServiceQueueSummary> serviceSummaries = targetServices.stream()
                .map(service -> buildServiceSummary(
                        service,
                        tokensByService.getOrDefault(service.getId(), List.of())
                ))
                .toList();

        long totalWaiting = countByStatus(tokens, TokenStatus.WAITING);
        long totalCalled = countByStatus(tokens, TokenStatus.CALLED);
        long totalServing = countByStatus(tokens, TokenStatus.SERVING);
        long totalCompleted = countByStatus(tokens, TokenStatus.COMPLETED);
        long totalCancelled = countByStatus(tokens, TokenStatus.CANCELLED);

        return new AdminQueueSummaryResponse(
                date,
                serviceId,
                totalWaiting,
                totalCalled,
                totalServing,
                totalCompleted,
                totalCancelled,
                tokens.size(),
                serviceSummaries
        );
    }

    @Transactional(readOnly = true)
    public List<AdminQueueTokenResponse> getQueueTokens(LocalDate date, Long serviceId) {
        if (serviceId != null) {
            ensureServiceExists(serviceId);
        }
        return loadTokens(date, serviceId).stream()
                .map(AdminQueueTokenResponse::from)
                .toList();
    }

    private List<ServiceOffering> resolveTargetServices(Long serviceId) {
        if (serviceId != null) {
            return List.of(ensureServiceExists(serviceId));
        }
        return serviceRepository.findAll(Sort.by(Sort.Direction.ASC, "name"));
    }

    private ServiceOffering ensureServiceExists(Long serviceId) {
        return serviceRepository.findById(serviceId)
                .orElseThrow(() -> new ResourceNotFoundException("Service not found with id: " + serviceId));
    }

    private List<QueueToken> loadTokens(LocalDate date, Long serviceId) {
        if (serviceId != null) {
            return queueTokenRepository.findByServiceIdAndAppointmentDateOrderBySequenceNumberAsc(serviceId, date);
        }
        return queueTokenRepository.findByAppointmentDateOrderByServiceIdAscSequenceNumberAsc(date);
    }

    private AdminServiceQueueSummary buildServiceSummary(ServiceOffering service, List<QueueToken> tokens) {
        long waiting = countByStatus(tokens, TokenStatus.WAITING);
        long called = countByStatus(tokens, TokenStatus.CALLED);
        long serving = countByStatus(tokens, TokenStatus.SERVING);
        long completed = countByStatus(tokens, TokenStatus.COMPLETED);
        long cancelled = countByStatus(tokens, TokenStatus.CANCELLED);

        return new AdminServiceQueueSummary(
                service.getId(),
                service.getName(),
                service.getDurationMinutes(),
                service.getIsActive(),
                waiting,
                called,
                serving,
                completed,
                cancelled,
                tokens.size(),
                tokenNumbersForStatus(tokens, TokenStatus.SERVING),
                tokenNumbersForStatus(tokens, TokenStatus.CALLED),
                tokenNumbersForStatus(tokens, TokenStatus.WAITING)
        );
    }

    private long countByStatus(List<QueueToken> tokens, TokenStatus status) {
        return tokens.stream().filter(t -> t.getStatus() == status).count();
    }

    private List<String> tokenNumbersForStatus(List<QueueToken> tokens, TokenStatus status) {
        return tokens.stream()
                .filter(t -> t.getStatus() == status)
                .map(QueueToken::getTokenNumber)
                .toList();
    }
}
