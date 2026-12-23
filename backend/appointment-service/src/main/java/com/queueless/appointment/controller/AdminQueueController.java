package com.queueless.appointment.controller;

import com.queueless.appointment.dto.AdminQueueSummaryResponse;
import com.queueless.appointment.dto.AdminQueueTokenResponse;
import com.queueless.appointment.service.AdminQueueService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * Exposes read-only live queue monitoring endpoints strictly for ADMIN users.
 */
@RestController
@RequestMapping("/api/admin/queue")
@PreAuthorize("hasRole('ADMIN')")
public class AdminQueueController {

    private final AdminQueueService adminQueueService;

    public AdminQueueController(AdminQueueService adminQueueService) {
        this.adminQueueService = adminQueueService;
    }

    @GetMapping("/summary")
    public ResponseEntity<AdminQueueSummaryResponse> getQueueSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long serviceId
    ) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        return ResponseEntity.ok(adminQueueService.getQueueSummary(targetDate, serviceId));
    }

    @GetMapping("/tokens")
    public ResponseEntity<List<AdminQueueTokenResponse>> getQueueTokens(
            @RequestParam(required = false) Long serviceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        return ResponseEntity.ok(adminQueueService.getQueueTokens(targetDate, serviceId));
    }
}
