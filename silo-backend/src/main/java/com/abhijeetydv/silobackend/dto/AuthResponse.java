package com.abhijeetydv.silobackend.dto;

public record AuthResponse(
        String token,
        String name,
        String email,
        String role,
        boolean mustChangePassword
) {
    public AuthResponse(String token, String name, String email, String role) {
        this(token, name, email, role, false);
    }
}
