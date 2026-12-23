package com.queueless.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request payload for updating the authenticated user's basic profile.
 */
public record UpdateProfileRequest(
        @NotBlank(message = "Name is required")
        @Size(min = 2, max = 100, message = "Name must be between 2 and 100 characters")
        String name,

        @NotBlank(message = "Phone number is required")
        @Pattern(
                regexp = "^[0-9+\\-()\\s]{7,20}$",
                message = "Phone number must be 7 to 20 characters and contain only digits or + - ( )"
        )
        String phone
) {
}
