package com.queueless.appointment.dto;

import com.queueless.appointment.entity.ServiceOffering;

import java.time.LocalDateTime;

/**
 * Public and admin representation of a bookable service.
 */
public record ServiceResponse(
        Long id,
        String name,
        String description,
        Integer durationMinutes,
        Boolean isActive,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ServiceResponse from(ServiceOffering service) {
        return new ServiceResponse(
                service.getId(),
                service.getName(),
                service.getDescription(),
                service.getDurationMinutes(),
                service.getIsActive(),
                service.getCreatedAt(),
                service.getUpdatedAt()
        );
    }
}
