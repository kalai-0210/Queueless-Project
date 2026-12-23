package com.queueless.auth.dto;

/**
 * Login response containing the signed JWT metadata and basic user information.
 */
public record AuthResponse(
        String token,
        String tokenType,
        long expiresIn,
        UserResponse user
) {
}
