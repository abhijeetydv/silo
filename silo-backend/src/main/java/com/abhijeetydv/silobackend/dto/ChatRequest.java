package com.abhijeetydv.silobackend.dto;

import jakarta.validation.constraints.NotBlank;

public record ChatRequest(
        @NotBlank String question
) {}
