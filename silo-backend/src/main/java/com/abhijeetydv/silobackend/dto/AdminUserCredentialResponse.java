package com.abhijeetydv.silobackend.dto;

/**
 * One-time response returning user details alongside a newly generated temporary password.
 */
public record AdminUserCredentialResponse(
        AdminUserResponse user,
        String temporaryPassword
) {}
