package com.queueless.appointment.security;

import com.queueless.appointment.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Set;

/**
 * Verifies HS256 JWT tokens issued by Auth & User Service and extracts identity claims.
 */
@Service
public class JwtService {

    private static final Set<String> VALID_ROLES = Set.of("CUSTOMER", "STAFF", "ADMIN");

    private final JwtProperties jwtProperties;
    private SecretKey signingKey;

    public JwtService(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;
    }

    @PostConstruct
    void init() {
        String secret = jwtProperties.getSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "JWT_SECRET is not set. Configure the JWT_SECRET environment variable (minimum 32 characters)."
            );
        }
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET must be at least 32 bytes (256 bits) long for HS256 verification."
            );
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
    }

    public AuthenticatedUser parseAndValidate(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        Date expiration = claims.getExpiration();
        if (expiration == null || !expiration.after(new Date())) {
            throw new JwtException("JWT token is expired");
        }

        Number userIdClaim = claims.get("userId", Number.class);
        String email = claims.get("email", String.class);
        if (email == null || email.isBlank()) {
            email = claims.getSubject();
        }
        String role = claims.get("role", String.class);

        if (userIdClaim == null || email == null || email.isBlank() || role == null || !VALID_ROLES.contains(role)) {
            throw new JwtException("JWT token is missing required QueueLess identity claims");
        }

        return new AuthenticatedUser(userIdClaim.longValue(), email, role);
    }
}
