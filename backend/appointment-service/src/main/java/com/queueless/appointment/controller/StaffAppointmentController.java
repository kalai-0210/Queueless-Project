package com.queueless.appointment.controller;

import com.queueless.appointment.dto.AppointmentResponse;
import com.queueless.appointment.dto.UpdateAppointmentStatusRequest;
import com.queueless.appointment.entity.AppointmentStatus;
import com.queueless.appointment.service.AppointmentService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * Staff desk endpoints for viewing schedules and updating appointment lifecycle statuses.
 */
@RestController
@RequestMapping("/api/staff/appointments")
@PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
public class StaffAppointmentController {

    private final AppointmentService appointmentService;

    public StaffAppointmentController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    @GetMapping
    public ResponseEntity<List<AppointmentResponse>> getStaffAppointments(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) AppointmentStatus status,
            @RequestParam(required = false) Long serviceId
    ) {
        return ResponseEntity.ok(appointmentService.getAppointmentsForStaff(date, status, serviceId));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<AppointmentResponse> updateAppointmentStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateAppointmentStatusRequest request
    ) {
        return ResponseEntity.ok(appointmentService.updateAppointmentStatusForStaff(id, request.status()));
    }
}
