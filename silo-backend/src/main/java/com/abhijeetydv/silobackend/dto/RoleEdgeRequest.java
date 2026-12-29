package com.abhijeetydv.silobackend.dto;

import jakarta.validation.constraints.NotNull;

public record RoleEdgeRequest(
        @NotNull(message = "Parent role ID is required")
        Long parentRoleId,

        @NotNull(message = "Child role ID is required")
        Long childRoleId
) {}
