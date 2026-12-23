package com.queueless.appointment.service;

import com.queueless.appointment.dto.AdminAnalyticsReportResponse;
import com.queueless.appointment.dto.AdminAnalyticsSummaryResponse;
import com.queueless.appointment.dto.AdminDailyAnalyticsResponse;
import com.queueless.appointment.dto.AdminServiceAnalyticsResponse;
import com.queueless.appointment.dto.AdminTokenAnalyticsResponse;
import com.queueless.appointment.entity.AppointmentStatus;
import com.queueless.appointment.entity.ServiceOffering;
import com.queueless.appointment.entity.TokenStatus;
import com.queueless.appointment.exception.InvalidAppointmentException;
import com.queueless.appointment.exception.ResourceNotFoundException;
import com.queueless.appointment.repository.AppointmentRepository;
import com.queueless.appointment.repository.QueueTokenRepository;
import com.queueless.appointment.repository.ServiceOfferingRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Provides read-only aggregated historical statistics for Admin Analytics & Reports
 * without exposing customer personal information.
 */
@Service
public class AdminAnalyticsService {

    private final AppointmentRepository appointmentRepository;
    private final QueueTokenRepository queueTokenRepository;
    private final ServiceOfferingRepository serviceRepository;

    public AdminAnalyticsService(
            AppointmentRepository appointmentRepository,
            QueueTokenRepository queueTokenRepository,
            ServiceOfferingRepository serviceRepository
    ) {
        this.appointmentRepository = appointmentRepository;
        this.queueTokenRepository = queueTokenRepository;
        this.serviceRepository = serviceRepository;
    }

    @Transactional(readOnly = true)
    public AdminAnalyticsReportResponse getAnalyticsReport(
            LocalDate startDate,
            LocalDate endDate,
            Long serviceId
    ) {
        LocalDate resolvedStart = startDate != null
                ? startDate
                : (endDate != null ? endDate : LocalDate.now().minusDays(6));
        LocalDate resolvedEnd = endDate != null
                ? endDate
                : (startDate != null ? startDate : LocalDate.now().plusDays(7));

        if (resolvedStart.isAfter(resolvedEnd)) {
            throw new InvalidAppointmentException("Start date cannot be after end date");
        }

        ServiceOffering selectedService = null;
        if (serviceId != null) {
            selectedService = serviceRepository.findById(serviceId)
                    .orElseThrow(() -> new ResourceNotFoundException("Service not found with id: " + serviceId));
        }

        AdminTokenAnalyticsResponse tokenStats = buildTokenStats(resolvedStart, resolvedEnd, serviceId);
        AdminAnalyticsSummaryResponse summary = buildSummary(resolvedStart, resolvedEnd, serviceId, tokenStats.totalTokens());
        List<AdminServiceAnalyticsResponse> serviceStats = buildServiceStats(
                resolvedStart, resolvedEnd, serviceId, selectedService
        );
        List<AdminDailyAnalyticsResponse> dailyStats = buildDailyStats(resolvedStart, resolvedEnd, serviceId);

        return new AdminAnalyticsReportResponse(
                resolvedStart,
                resolvedEnd,
                serviceId,
                selectedService != null ? selectedService.getName() : null,
                summary,
                tokenStats,
                serviceStats,
                dailyStats
        );
    }

    private AdminAnalyticsSummaryResponse buildSummary(
            LocalDate startDate,
            LocalDate endDate,
            Long serviceId,
            long totalTokens
    ) {
        Map<AppointmentStatus, Long> counts = new EnumMap<>(AppointmentStatus.class);
        for (Object[] row : appointmentRepository.countAppointmentsByStatusInRange(startDate, endDate, serviceId)) {
            AppointmentStatus status = (AppointmentStatus) row[0];
            long count = ((Number) row[1]).longValue();
            counts.put(status, count);
        }

        long booked = counts.getOrDefault(AppointmentStatus.BOOKED, 0L);
        long confirmed = counts.getOrDefault(AppointmentStatus.CONFIRMED, 0L);
        long completed = counts.getOrDefault(AppointmentStatus.COMPLETED, 0L);
        long cancelled = counts.getOrDefault(AppointmentStatus.CANCELLED, 0L);
        long total = booked + confirmed + completed + cancelled;

        return new AdminAnalyticsSummaryResponse(total, booked, confirmed, completed, cancelled, totalTokens);
    }

    private AdminTokenAnalyticsResponse buildTokenStats(
            LocalDate startDate,
            LocalDate endDate,
            Long serviceId
    ) {
        Map<TokenStatus, Long> counts = new EnumMap<>(TokenStatus.class);
        for (Object[] row : queueTokenRepository.countTokensByStatusInRange(startDate, endDate, serviceId)) {
            TokenStatus status = (TokenStatus) row[0];
            long count = ((Number) row[1]).longValue();
            counts.put(status, count);
        }

        long waiting = counts.getOrDefault(TokenStatus.WAITING, 0L);
        long called = counts.getOrDefault(TokenStatus.CALLED, 0L);
        long serving = counts.getOrDefault(TokenStatus.SERVING, 0L);
        long completed = counts.getOrDefault(TokenStatus.COMPLETED, 0L);
        long cancelled = counts.getOrDefault(TokenStatus.CANCELLED, 0L);
        long total = waiting + called + serving + completed + cancelled;

        return new AdminTokenAnalyticsResponse(waiting, called, serving, completed, cancelled, total);
    }

    private List<AdminServiceAnalyticsResponse> buildServiceStats(
            LocalDate startDate,
            LocalDate endDate,
            Long serviceId,
            ServiceOffering selectedService
    ) {
        List<ServiceOffering> targetServices = selectedService != null
                ? List.of(selectedService)
                : serviceRepository.findAll(Sort.by(Sort.Direction.ASC, "name"));

        Map<Long, Map<AppointmentStatus, Long>> apptsByService = new HashMap<>();
        for (Object[] row : appointmentRepository.countAppointmentsByServiceAndStatusInRange(
                startDate, endDate, serviceId)) {
            Long sId = ((Number) row[0]).longValue();
            AppointmentStatus status = (AppointmentStatus) row[2];
            long count = ((Number) row[3]).longValue();
            apptsByService.computeIfAbsent(sId, k -> new EnumMap<>(AppointmentStatus.class))
                    .put(status, count);
        }

        Map<Long, Long> tokensByService = new HashMap<>();
        for (Object[] row : queueTokenRepository.countTokensByServiceInRange(startDate, endDate, serviceId)) {
            Long sId = ((Number) row[0]).longValue();
            long count = ((Number) row[1]).longValue();
            tokensByService.put(sId, count);
        }

        return targetServices.stream()
                .map(service -> {
                    Map<AppointmentStatus, Long> statusMap = apptsByService.getOrDefault(
                            service.getId(), Map.of());
                    long booked = statusMap.getOrDefault(AppointmentStatus.BOOKED, 0L);
                    long confirmed = statusMap.getOrDefault(AppointmentStatus.CONFIRMED, 0L);
                    long completed = statusMap.getOrDefault(AppointmentStatus.COMPLETED, 0L);
                    long cancelled = statusMap.getOrDefault(AppointmentStatus.CANCELLED, 0L);
                    long totalAppointments = booked + confirmed + completed + cancelled;
                    long totalTokens = tokensByService.getOrDefault(service.getId(), 0L);

                    return new AdminServiceAnalyticsResponse(
                            service.getId(),
                            service.getName(),
                            service.getIsActive(),
                            totalAppointments,
                            completed,
                            cancelled,
                            totalTokens
                    );
                })
                .sorted(Comparator.comparingLong(AdminServiceAnalyticsResponse::totalAppointments).reversed()
                        .thenComparing(AdminServiceAnalyticsResponse::serviceName))
                .toList();
    }

    private List<AdminDailyAnalyticsResponse> buildDailyStats(
            LocalDate startDate,
            LocalDate endDate,
            Long serviceId
    ) {
        Map<LocalDate, Map<AppointmentStatus, Long>> dailyAppointments = new TreeMap<>();
        for (Object[] row : appointmentRepository.countDailyAppointmentsByStatusInRange(
                startDate, endDate, serviceId)) {
            LocalDate date = (LocalDate) row[0];
            AppointmentStatus status = (AppointmentStatus) row[1];
            long count = ((Number) row[2]).longValue();
            dailyAppointments.computeIfAbsent(date, k -> new EnumMap<>(AppointmentStatus.class))
                    .put(status, count);
        }

        Map<LocalDate, Long> dailyTokens = new LinkedHashMap<>();
        for (Object[] row : queueTokenRepository.countDailyTokensInRange(startDate, endDate, serviceId)) {
            LocalDate date = (LocalDate) row[0];
            long count = ((Number) row[1]).longValue();
            dailyTokens.put(date, count);
            dailyAppointments.putIfAbsent(date, Map.of());
        }

        return dailyAppointments.entrySet().stream()
                .map(entry -> {
                    LocalDate date = entry.getKey();
                    Map<AppointmentStatus, Long> statusMap = entry.getValue();
                    long booked = statusMap.getOrDefault(AppointmentStatus.BOOKED, 0L);
                    long confirmed = statusMap.getOrDefault(AppointmentStatus.CONFIRMED, 0L);
                    long completed = statusMap.getOrDefault(AppointmentStatus.COMPLETED, 0L);
                    long cancelled = statusMap.getOrDefault(AppointmentStatus.CANCELLED, 0L);
                    long total = booked + confirmed + completed + cancelled;
                    long totalTokens = dailyTokens.getOrDefault(date, 0L);

                    return new AdminDailyAnalyticsResponse(
                            date,
                            total,
                            booked,
                            confirmed,
                            completed,
                            cancelled,
                            totalTokens
                    );
                })
                .toList();
    }
}
