package com.abhijeetydv.silobackend.dto;

import com.abhijeetydv.silobackend.model.RoleEntity;

import java.time.Instant;

public record RoleResponse(
        Long id,
        String name,
        String displayName,
        boolean active,
        boolean isAdmin,
        Instant createdAt,
        Instant updatedAt
) {
    public static RoleResponse from(RoleEntity role) {
        return new RoleResponse(
                role.getId(),
                role.getName(),
                role.getDisplayName(),
                role.isActive(),
                role.isAdmin(),
                role.getCreatedAt(),
                role.getUpdatedAt()
        );
    }
}
