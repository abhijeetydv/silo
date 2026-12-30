package com.abhijeetydv.silobackend.dto;

import com.abhijeetydv.silobackend.model.User;

import java.time.Instant;

/**
 * Safe admin-facing representation of a user account, excluding password and tokenVersion.
 */
public record AdminUserResponse(
        Long id,
        String name,
        String email,
        String role,
        boolean isAdmin,
        boolean active,
        boolean mustChangePassword,
        Instant tempPasswordExpiresAt,
        boolean isImmutable,
        Instant createdAt,
        Instant updatedAt
) {
    public AdminUserResponse(
            Long id,
            String name,
            String email,
            String role,
            boolean isAdmin,
            boolean active,
            boolean mustChangePassword,
            Instant tempPasswordExpiresAt,
            Instant createdAt,
            Instant updatedAt
    ) {
        this(id, name, email, role, isAdmin, active, mustChangePassword, tempPasswordExpiresAt, false, createdAt, updatedAt);
    }

    public static AdminUserResponse from(User user) {
        return new AdminUserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole().getName(),
                user.getRole().isAdmin(),
                user.isActive(),
                user.isMustChangePassword(),
                user.getTempPasswordExpiresAt(),
                user.isImmutable(),
                user.getCreatedAt(),
                user.getUpdatedAt());
    }
}
