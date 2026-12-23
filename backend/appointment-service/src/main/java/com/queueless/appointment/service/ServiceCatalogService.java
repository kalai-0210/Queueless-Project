package com.queueless.appointment.service;

import com.queueless.appointment.dto.ServiceRequest;
import com.queueless.appointment.dto.ServiceResponse;
import com.queueless.appointment.entity.ServiceOffering;
import com.queueless.appointment.exception.DuplicateResourceException;
import com.queueless.appointment.exception.ResourceNotFoundException;
import com.queueless.appointment.repository.ServiceOfferingRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Manages the QueueLess service catalog for both public browsing and admin maintenance.
 */
@Service
public class ServiceCatalogService {

    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.ASC, "name");

    private final ServiceOfferingRepository serviceRepository;

    public ServiceCatalogService(ServiceOfferingRepository serviceRepository) {
        this.serviceRepository = serviceRepository;
    }

    @Transactional(readOnly = true)
    public List<ServiceResponse> getActiveServices() {
        return serviceRepository.findByIsActiveTrue(DEFAULT_SORT)
                .stream()
                .map(ServiceResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ServiceResponse getActiveServiceById(Long id) {
        ServiceOffering service = serviceRepository.findByIdAndIsActiveTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("Active service not found with id: " + id));
        return ServiceResponse.from(service);
    }

    @Transactional(readOnly = true)
    public List<ServiceResponse> getAllServicesForAdmin() {
        return serviceRepository.findAll(DEFAULT_SORT)
                .stream()
                .map(ServiceResponse::from)
                .toList();
    }

    @Transactional
    public ServiceResponse createService(ServiceRequest request) {
        String trimmedName = request.name().trim();
        if (serviceRepository.existsByNameIgnoreCase(trimmedName)) {
            throw new DuplicateResourceException("A service with name '" + trimmedName + "' already exists");
        }

        ServiceOffering service = new ServiceOffering(
                trimmedName,
                request.description().trim(),
                request.durationMinutes(),
                true
        );
        return ServiceResponse.from(serviceRepository.save(service));
    }

    @Transactional
    public ServiceResponse updateService(Long id, ServiceRequest request) {
        ServiceOffering service = serviceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Service not found with id: " + id));

        String trimmedName = request.name().trim();
        if (serviceRepository.existsByNameIgnoreCaseAndIdNot(trimmedName, id)) {
            throw new DuplicateResourceException("A service with name '" + trimmedName + "' already exists");
        }

        service.setName(trimmedName);
        service.setDescription(request.description().trim());
        service.setDurationMinutes(request.durationMinutes());
        return ServiceResponse.from(serviceRepository.save(service));
    }

    @Transactional
    public ServiceResponse updateServiceStatus(Long id, boolean active) {
        ServiceOffering service = serviceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Service not found with id: " + id));
        service.setIsActive(active);
        return ServiceResponse.from(serviceRepository.save(service));
    }
}
