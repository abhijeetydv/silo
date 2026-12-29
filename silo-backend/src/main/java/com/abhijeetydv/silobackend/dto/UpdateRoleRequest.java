package com.abhijeetydv.silobackend.dto;

import jakarta.validation.constraints.Size;

public record UpdateRoleRequest(
        @Size(max = 100, message = "Display name must be at most 100 characters")
        String displayName,
        Boolean active
) {}
