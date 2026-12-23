package com.queueless.appointment.security;

/**
 * Immutable principal extracted from validated JWT claims without querying Auth Service DB.
 */
public record AuthenticatedUser(
        Long userId,
        String email,
        String role
) {
    public boolean isAdmin() {
        return "ADMIN".equalsIgnoreCase(role);
    }

    public boolean isStaff() {
        return "STAFF".equalsIgnoreCase(role);
    }

    public boolean isCustomer() {
        return "CUSTOMER".equalsIgnoreCase(role);
    }
}
