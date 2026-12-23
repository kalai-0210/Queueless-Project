package com.queueless.appointment.service;

import com.queueless.appointment.entity.QueueCounter;
import com.queueless.appointment.entity.ServiceOffering;
import com.queueless.appointment.exception.ResourceNotFoundException;
import com.queueless.appointment.repository.QueueCounterRepository;
import com.queueless.appointment.repository.ServiceOfferingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Initializes per-(service, appointmentDate) coordination records in an isolated
 * transaction so concurrent first-time requests can safely catch unique-key races.
 */
@Service
public class QueueCounterCoordinator {

    private final QueueCounterRepository queueCounterRepository;
    private final ServiceOfferingRepository serviceRepository;

    public QueueCounterCoordinator(
            QueueCounterRepository queueCounterRepository,
            ServiceOfferingRepository serviceRepository
    ) {
        this.queueCounterRepository = queueCounterRepository;
        this.serviceRepository = serviceRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void createCounterIfAbsent(Long serviceId, LocalDate appointmentDate) {
        ServiceOffering service = serviceRepository.findById(serviceId)
                .orElseThrow(() -> new ResourceNotFoundException("Service not found with id: " + serviceId));
        queueCounterRepository.saveAndFlush(new QueueCounter(service, appointmentDate));
    }
}
