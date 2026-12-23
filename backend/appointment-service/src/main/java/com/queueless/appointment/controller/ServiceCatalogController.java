package com.queueless.appointment.controller;

import com.queueless.appointment.dto.ServiceRequest;
import com.queueless.appointment.dto.ServiceResponse;
import com.queueless.appointment.dto.ServiceStatusRequest;
import com.queueless.appointment.service.ServiceCatalogService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Exposes public service browsing endpoints and admin service management APIs.
 */
@RestController
public class ServiceCatalogController {

    private final ServiceCatalogService serviceCatalogService;

    public ServiceCatalogController(ServiceCatalogService serviceCatalogService) {
        this.serviceCatalogService = serviceCatalogService;
    }

    @GetMapping("/api/services")
    public ResponseEntity<List<ServiceResponse>> getActiveServices() {
        return ResponseEntity.ok(serviceCatalogService.getActiveServices());
    }

    @GetMapping("/api/services/{id}")
    public ResponseEntity<ServiceResponse> getActiveServiceById(@PathVariable Long id) {
        return ResponseEntity.ok(serviceCatalogService.getActiveServiceById(id));
    }

    @PostMapping("/api/services")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ServiceResponse> createService(@Valid @RequestBody ServiceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(serviceCatalogService.createService(request));
    }

    @PutMapping("/api/services/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ServiceResponse> updateService(
            @PathVariable Long id,
            @Valid @RequestBody ServiceRequest request
    ) {
        return ResponseEntity.ok(serviceCatalogService.updateService(id, request));
    }

    @PatchMapping("/api/services/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ServiceResponse> updateServiceStatus(
            @PathVariable Long id,
            @Valid @RequestBody ServiceStatusRequest request
    ) {
        return ResponseEntity.ok(serviceCatalogService.updateServiceStatus(id, request.isActive()));
    }

    @GetMapping("/api/admin/services")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<ServiceResponse>> getAllServicesForAdmin() {
        return ResponseEntity.ok(serviceCatalogService.getAllServicesForAdmin());
    }
}
