package com.queueless.appointment.controller;

import com.queueless.appointment.dto.CustomerQueueStatusResponse;
import com.queueless.appointment.security.AuthenticatedUser;
import com.queueless.appointment.service.CustomerQueueService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Exposes customer-only live queue tracking endpoints for their own appointments.
 */
@RestController
@RequestMapping("/api/appointments")
@PreAuthorize("hasRole('CUSTOMER')")
public class CustomerQueueController {

    private final CustomerQueueService customerQueueService;

    public CustomerQueueController(CustomerQueueService customerQueueService) {
        this.customerQueueService = customerQueueService;
    }

    @GetMapping("/my/queue")
    public ResponseEntity<List<CustomerQueueStatusResponse>> getMyLiveQueue(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(customerQueueService.getMyActiveQueueStatuses(currentUser.userId()));
    }

    @GetMapping("/{appointmentId}/queue")
    public ResponseEntity<CustomerQueueStatusResponse> getAppointmentLiveQueue(
            @PathVariable Long appointmentId,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(customerQueueService.getAppointmentQueueStatus(appointmentId, currentUser));
    }
}
