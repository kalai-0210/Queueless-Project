package com.queueless.appointment;

import com.queueless.appointment.entity.Appointment;
import com.queueless.appointment.entity.AppointmentStatus;
import com.queueless.appointment.entity.QueueCounter;
import com.queueless.appointment.entity.QueueToken;
import com.queueless.appointment.entity.ServiceOffering;
import com.queueless.appointment.entity.TokenStatus;
import com.queueless.appointment.repository.AppointmentRepository;
import com.queueless.appointment.repository.QueueCounterRepository;
import com.queueless.appointment.repository.QueueTokenRepository;
import com.queueless.appointment.repository.ServiceOfferingRepository;
import com.queueless.appointment.service.NotificationService;
import com.queueless.appointment.service.QueueCounterCoordinator;
import com.queueless.appointment.service.StaffQueueService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Guards against the MySQL InnoDB gap-lock self-deadlock by asserting that
 * PESSIMISTIC_WRITE FOR UPDATE is never acquired before REQUIRES_NEW counter creation.
 */
@ExtendWith(MockitoExtension.class)
class StaffQueueServiceLockOrderingTest {

    @Mock
    private QueueTokenRepository queueTokenRepository;
    @Mock
    private QueueCounterRepository queueCounterRepository;
    @Mock
    private QueueCounterCoordinator queueCounterCoordinator;
    @Mock
    private ServiceOfferingRepository serviceRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private StaffQueueService staffQueueService;

    @Test
    void callNextChecksCounterExistenceWithoutLockBeforeRequiresNewInsertThenAcquiresForUpdateLock() {
        Long serviceId = 1L;
        LocalDate date = LocalDate.of(2026, 12, 23);

        ServiceOffering service = new ServiceOffering("Doctor Consultation", "Checkup", 20, true);
        service.setId(serviceId);

        Appointment appointment = new Appointment();
        appointment.setId(14L);
        appointment.setAppointmentReference("QL-20261223-CHQU3R");
        appointment.setCustomerId(101L);
        appointment.setService(service);
        appointment.setAppointmentDate(date);
        appointment.setPreferredTime(LocalTime.of(10, 0));
        appointment.setStatus(AppointmentStatus.CONFIRMED);

        QueueToken waitingToken = new QueueToken();
        waitingToken.setId(11L);
        waitingToken.setAppointment(appointment);
        waitingToken.setService(service);
        waitingToken.setAppointmentDate(date);
        waitingToken.setSequenceNumber(1);
        waitingToken.setTokenNumber("001");
        waitingToken.setStatus(TokenStatus.WAITING);

        when(serviceRepository.existsById(serviceId)).thenReturn(true);
        when(queueCounterRepository.existsByServiceIdAndAppointmentDate(serviceId, date)).thenReturn(false);
        when(queueCounterRepository.findByServiceIdAndAppointmentDateForUpdate(serviceId, date))
                .thenReturn(Optional.of(new QueueCounter(service, date)));
        when(queueTokenRepository.findActiveCounterTokensForUpdate(eq(serviceId), eq(date), anyList()))
                .thenReturn(Collections.emptyList());
        when(queueTokenRepository.findEligibleWaitingTokensForUpdate(serviceId, date))
                .thenReturn(List.of(waitingToken));
        when(queueTokenRepository.save(any(QueueToken.class))).thenAnswer(inv -> inv.getArgument(0));

        staffQueueService.callNextToken(serviceId, date);

        InOrder order = inOrder(queueCounterRepository, queueCounterCoordinator);
        order.verify(queueCounterRepository).existsByServiceIdAndAppointmentDate(serviceId, date);
        order.verify(queueCounterCoordinator).createCounterIfAbsent(serviceId, date);
        order.verify(queueCounterRepository).findByServiceIdAndAppointmentDateForUpdate(serviceId, date);
    }

    @Test
    void callNextSkipsRequiresNewInsertWhenCounterAlreadyExists() {
        Long serviceId = 1L;
        LocalDate date = LocalDate.of(2026, 12, 23);

        ServiceOffering service = new ServiceOffering("Doctor Consultation", "Checkup", 20, true);
        service.setId(serviceId);

        Appointment appointment = new Appointment();
        appointment.setId(16L);
        appointment.setAppointmentReference("QL-20261223-ZTWSJS");
        appointment.setCustomerId(101L);
        appointment.setService(service);
        appointment.setAppointmentDate(date);
        appointment.setPreferredTime(LocalTime.of(10, 30));
        appointment.setStatus(AppointmentStatus.CONFIRMED);

        QueueToken waitingToken = new QueueToken();
        waitingToken.setId(13L);
        waitingToken.setAppointment(appointment);
        waitingToken.setService(service);
        waitingToken.setAppointmentDate(date);
        waitingToken.setSequenceNumber(3);
        waitingToken.setTokenNumber("003");
        waitingToken.setStatus(TokenStatus.WAITING);

        when(serviceRepository.existsById(serviceId)).thenReturn(true);
        when(queueCounterRepository.existsByServiceIdAndAppointmentDate(serviceId, date)).thenReturn(true);
        when(queueCounterRepository.findByServiceIdAndAppointmentDateForUpdate(serviceId, date))
                .thenReturn(Optional.of(new QueueCounter(service, date)));
        when(queueTokenRepository.findActiveCounterTokensForUpdate(eq(serviceId), eq(date), anyList()))
                .thenReturn(Collections.emptyList());
        when(queueTokenRepository.findEligibleWaitingTokensForUpdate(serviceId, date))
                .thenReturn(List.of(waitingToken));
        when(queueTokenRepository.save(any(QueueToken.class))).thenAnswer(inv -> inv.getArgument(0));

        staffQueueService.callNextToken(serviceId, date);

        verify(queueCounterCoordinator, never()).createCounterIfAbsent(any(), any());
        verify(queueCounterRepository).findByServiceIdAndAppointmentDateForUpdate(serviceId, date);
    }
}
