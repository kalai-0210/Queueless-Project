package com.queueless.appointment.controller;

import com.queueless.appointment.dto.CallNextTokenRequest;
import com.queueless.appointment.dto.QueueTokenResponse;
import com.queueless.appointment.dto.StaffQueueOverviewResponse;
import com.queueless.appointment.dto.UpdateTokenStatusRequest;
import com.queueless.appointment.service.StaffQueueService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/staff/queue")
@PreAuthorize("hasRole('STAFF')")
public class StaffQueueController {

    private final StaffQueueService staffQueueService;

    public StaffQueueController(StaffQueueService staffQueueService) {
        this.staffQueueService = staffQueueService;
    }

    @GetMapping
    public ResponseEntity<StaffQueueOverviewResponse> getQueueOverview(
            @RequestParam Long serviceId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return ResponseEntity.ok(staffQueueService.getQueueOverview(serviceId, date));
    }

    @GetMapping("/serving")
    public ResponseEntity<List<QueueTokenResponse>> getCurrentServingTokens(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        return ResponseEntity.ok(staffQueueService.getCurrentServingTokens(targetDate));
    }

    @PostMapping("/call-next")
    public ResponseEntity<QueueTokenResponse> callNextToken(
            @Valid @RequestBody CallNextTokenRequest request
    ) {
        return ResponseEntity.ok(staffQueueService.callNextToken(request.serviceId(), request.date()));
    }

    @PatchMapping("/tokens/{tokenId}/status")
    public ResponseEntity<QueueTokenResponse> updateTokenStatus(
            @PathVariable Long tokenId,
            @Valid @RequestBody UpdateTokenStatusRequest request
    ) {
        return ResponseEntity.ok(staffQueueService.updateTokenStatus(tokenId, request.status()));
    }
}
