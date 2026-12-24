package com.abhijeetydv.silobackend.dto;

import com.abhijeetydv.silobackend.model.Role;

public record AuthResponse(
        String token,
        String email,
        Role role
) {}
