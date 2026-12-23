package com.queueless.appointment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Per-(service, appointmentDate) coordination row locked with PESSIMISTIC_WRITE
 * to serialize Call Next operations without blocking other services or dates.
 */
@Entity
@Table(
        name = "queue_counters",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_queue_counters_service_date",
                        columnNames = {"service_id", "appointment_date"}
                )
        }
)
public class QueueCounter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_id", nullable = false)
    private ServiceOffering service;

    @Column(name = "appointment_date", nullable = false)
    private LocalDate appointmentDate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public QueueCounter() {
    }

    public QueueCounter(ServiceOffering service, LocalDate appointmentDate) {
        this.service = service;
        this.appointmentDate = appointmentDate;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public ServiceOffering getService() {
        return service;
    }

    public LocalDate getAppointmentDate() {
        return appointmentDate;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
