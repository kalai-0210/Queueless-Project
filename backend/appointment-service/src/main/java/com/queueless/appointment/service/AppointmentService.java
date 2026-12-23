package com.queueless.appointment.service;

import com.queueless.appointment.dto.AppointmentResponse;
import com.queueless.appointment.dto.CreateAppointmentRequest;
import com.queueless.appointment.entity.Appointment;
import com.queueless.appointment.entity.AppointmentStatus;
import com.queueless.appointment.entity.QueueToken;
import com.queueless.appointment.entity.ServiceOffering;
import com.queueless.appointment.entity.TokenStatus;
import com.queueless.appointment.exception.InvalidAppointmentException;
import com.queueless.appointment.exception.ResourceNotFoundException;
import com.queueless.appointment.repository.AppointmentRepository;
import com.queueless.appointment.repository.QueueTokenRepository;
import com.queueless.appointment.repository.ServiceOfferingRepository;
import com.queueless.appointment.security.AuthenticatedUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Handles appointment booking, customer history, ownership checks, cancellation, and admin queries.
 */
@Service
public class AppointmentService {

    private static final DateTimeFormatter REF_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final String REF_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AppointmentRepository appointmentRepository;
    private final ServiceOfferingRepository serviceRepository;
    private final QueueTokenRepository queueTokenRepository;
    private final NotificationService notificationService;

    public AppointmentService(
            AppointmentRepository appointmentRepository,
            ServiceOfferingRepository serviceRepository,
            QueueTokenRepository queueTokenRepository,
            NotificationService notificationService
    ) {
        this.appointmentRepository = appointmentRepository;
        this.serviceRepository = serviceRepository;
        this.queueTokenRepository = queueTokenRepository;
        this.notificationService = notificationService;
    }

    @Transactional
    public AppointmentResponse bookAppointment(CreateAppointmentRequest request, AuthenticatedUser currentUser) {
        // Lock the target service row so concurrent bookings for the same service allocate sequential tokens safely
        ServiceOffering service = serviceRepository.findByIdForUpdate(request.serviceId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Service not found with id: " + request.serviceId()
                ));

        if (!Boolean.TRUE.equals(service.getIsActive())) {
            throw new InvalidAppointmentException(
                    "Service '" + service.getName() + "' is currently inactive and cannot be booked"
            );
        }

        validateAppointmentSchedule(request.appointmentDate(), request.preferredTime());

        Appointment appointment = new Appointment();
        appointment.setAppointmentReference(generateUniqueReference(request.appointmentDate()));
        appointment.setCustomerId(currentUser.userId());
        appointment.setService(service);
        appointment.setAppointmentDate(request.appointmentDate());
        appointment.setPreferredTime(request.preferredTime());
        appointment.setStatus(AppointmentStatus.BOOKED);
        appointment.setPurpose(request.purpose().trim());

        Appointment savedAppointment = appointmentRepository.save(appointment);
        QueueToken savedToken = allocateTokenForAppointment(savedAppointment, service, request.appointmentDate());
        savedAppointment.setQueueToken(savedToken);

        return AppointmentResponse.from(savedAppointment);
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> getMyAppointments(Long customerId, AppointmentStatus status) {
        List<Appointment> appointments = status != null
                ? appointmentRepository.findByCustomerIdAndStatusOrderByAppointmentDateAscPreferredTimeAsc(customerId, status)
                : appointmentRepository.findByCustomerIdOrderByAppointmentDateAscPreferredTimeAsc(customerId);

        return appointments.stream()
                .map(AppointmentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public AppointmentResponse getAppointmentById(Long appointmentId, AuthenticatedUser currentUser) {
        Appointment appointment = findAppointmentWithService(appointmentId);
        ensureCanAccessAppointment(appointment, currentUser);
        return AppointmentResponse.from(appointment);
    }

    @Transactional
    public AppointmentResponse cancelAppointment(Long appointmentId, AuthenticatedUser currentUser) {
        Appointment appointment = findAppointmentWithServiceForUpdate(appointmentId);
        ensureCanAccessAppointment(appointment, currentUser);

        if (appointment.getStatus() == AppointmentStatus.COMPLETED) {
            throw new InvalidAppointmentException("Completed appointments cannot be cancelled");
        }
        if (appointment.getStatus() == AppointmentStatus.CANCELLED) {
            throw new InvalidAppointmentException("This appointment is already cancelled");
        }
        ensureTokenAllowsCancellation(appointment);

        appointment.setStatus(AppointmentStatus.CANCELLED);
        Appointment updated = appointmentRepository.save(appointment);
        markTokenCancelledIfPresent(updated);
        notificationService.notifyAppointmentCancelled(updated, updated.getQueueToken());
        return AppointmentResponse.from(updated);
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> getAppointmentsForStaff(
            LocalDate date,
            AppointmentStatus status,
            Long serviceId
    ) {
        return appointmentRepository.findForStaffWithFilters(date, status, serviceId)
                .stream()
                .map(AppointmentResponse::from)
                .toList();
    }

    @Transactional
    public AppointmentResponse updateAppointmentStatusForStaff(
            Long appointmentId,
            AppointmentStatus targetStatus
    ) {
        Appointment appointment = findAppointmentWithServiceForUpdate(appointmentId);
        validateStatusTransition(appointment.getStatus(), targetStatus);
        if (targetStatus == AppointmentStatus.CANCELLED) {
            ensureTokenAllowsCancellation(appointment);
        }

        appointment.setStatus(targetStatus);
        Appointment updated = appointmentRepository.save(appointment);
        if (targetStatus == AppointmentStatus.CANCELLED) {
            markTokenCancelledIfPresent(updated);
            notificationService.notifyAppointmentCancelled(updated, updated.getQueueToken());
        } else if (targetStatus == AppointmentStatus.COMPLETED) {
            markTokenCompletedIfPresent(updated);
            notificationService.notifyAppointmentCompleted(updated, updated.getQueueToken());
        }
        return AppointmentResponse.from(updated);
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> getAllAppointmentsForAdmin(
            LocalDate date,
            AppointmentStatus status,
            Long serviceId
    ) {
        return appointmentRepository.findForStaffWithFilters(date, status, serviceId)
                .stream()
                .map(AppointmentResponse::from)
                .toList();
    }

    private Appointment findAppointmentWithService(Long appointmentId) {
        return appointmentRepository.findWithServiceById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found with id: " + appointmentId));
    }

    private Appointment findAppointmentWithServiceForUpdate(Long appointmentId) {
        return appointmentRepository.findWithServiceByIdForUpdate(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found with id: " + appointmentId));
    }

    private void ensureCanAccessAppointment(Appointment appointment, AuthenticatedUser currentUser) {
        if (currentUser.isAdmin() || currentUser.isStaff()) {
            return;
        }
        if (!appointment.getCustomerId().equals(currentUser.userId())) {
            throw new AccessDeniedException("You are not allowed to access another customer's appointment");
        }
    }

    private void validateStatusTransition(AppointmentStatus current, AppointmentStatus target) {
        if (current == AppointmentStatus.COMPLETED) {
            throw new InvalidAppointmentException("Completed appointments cannot be modified");
        }
        if (current == AppointmentStatus.CANCELLED) {
            throw new InvalidAppointmentException("Cancelled appointments cannot be modified");
        }
        if (current == target) {
            throw new InvalidAppointmentException("Appointment is already in status " + target);
        }
        if (current == AppointmentStatus.BOOKED && target == AppointmentStatus.COMPLETED) {
            throw new InvalidAppointmentException("Appointment must be confirmed before it can be marked as completed");
        }
        if (current == AppointmentStatus.CONFIRMED && target == AppointmentStatus.BOOKED) {
            throw new InvalidAppointmentException("Confirmed appointments cannot be reverted to BOOKED");
        }
    }

    private void validateAppointmentSchedule(LocalDate date, LocalTime time) {
        LocalDate today = LocalDate.now();
        if (date.isBefore(today)) {
            throw new InvalidAppointmentException("Appointment date cannot be in the past");
        }
        if (date.equals(today) && time.isBefore(LocalTime.now())) {
            throw new InvalidAppointmentException("Preferred time cannot be in the past for today's date");
        }
    }

    private String generateUniqueReference(LocalDate appointmentDate) {
        String dateSegment = appointmentDate.format(REF_DATE_FORMAT);
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder suffix = new StringBuilder(6);
            for (int i = 0; i < 6; i++) {
                suffix.append(REF_CHARS.charAt(RANDOM.nextInt(REF_CHARS.length())));
            }
            String candidate = "QL-" + dateSegment + "-" + suffix;
            if (!appointmentRepository.existsByAppointmentReference(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to generate a unique appointment reference");
    }

    private QueueToken allocateTokenForAppointment(
            Appointment appointment,
            ServiceOffering service,
            LocalDate appointmentDate
    ) {
        Integer maxSeq = queueTokenRepository.findMaxSequenceNumber(service.getId(), appointmentDate);
        int nextSeq = (maxSeq != null ? maxSeq : 0) + 1;

        QueueToken token = new QueueToken();
        token.setAppointment(appointment);
        token.setService(service);
        token.setAppointmentDate(appointmentDate);
        token.setSequenceNumber(nextSeq);
        token.setTokenNumber(String.format("%03d", nextSeq));
        token.setStatus(TokenStatus.WAITING);

        return queueTokenRepository.save(token);
    }

    private void ensureTokenAllowsCancellation(Appointment appointment) {
        queueTokenRepository.findByAppointmentId(appointment.getId()).ifPresent(token -> {
            if (token.getStatus() == TokenStatus.COMPLETED) {
                throw new InvalidAppointmentException("Appointments with a completed queue token cannot be cancelled");
            }
        });
    }

    private void markTokenCancelledIfPresent(Appointment appointment) {
        queueTokenRepository.findByAppointmentId(appointment.getId()).ifPresent(token -> {
            if (token.getStatus() == TokenStatus.COMPLETED || token.getStatus() == TokenStatus.CANCELLED) {
                return;
            }
            token.setStatus(TokenStatus.CANCELLED);
            QueueToken savedToken = queueTokenRepository.save(token);
            appointment.setQueueToken(savedToken);
        });
    }

    private void markTokenCompletedIfPresent(Appointment appointment) {
        queueTokenRepository.findByAppointmentId(appointment.getId()).ifPresent(token -> {
            if (token.getStatus() == TokenStatus.COMPLETED || token.getStatus() == TokenStatus.CANCELLED) {
                return;
            }
            token.setStatus(TokenStatus.COMPLETED);
            if (token.getCompletedAt() == null) {
                token.setCompletedAt(LocalDateTime.now());
            }
            QueueToken savedToken = queueTokenRepository.save(token);
            appointment.setQueueToken(savedToken);
        });
    }
}
