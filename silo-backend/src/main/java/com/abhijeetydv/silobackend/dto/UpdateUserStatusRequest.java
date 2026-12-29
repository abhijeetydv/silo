package com.abhijeetydv.silobackend.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Admin request payload for activating or deactivating a user account.
 */
public record UpdateUserStatusRequest(
        @NotNull Boolean active
) {
}
