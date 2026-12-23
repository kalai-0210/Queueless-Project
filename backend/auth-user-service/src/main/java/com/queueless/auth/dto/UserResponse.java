package com.queueless.auth.dto;

import com.queueless.auth.entity.Role;
import com.queueless.auth.entity.User;

import java.time.LocalDateTime;

/**
 * Public user representation returned by API endpoints. Never includes password hashes.
 */
public record UserResponse(
        Long id,
        String name,
        String email,
        String phone,
        Role role,
        LocalDateTime createdAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getPhone(),
                user.getRole(),
                user.getCreatedAt()
        );
    }
}
