package com.abhijeetydv.silobackend.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Single finalized turn in client-supplied conversation history.
 */
public record ChatMessage(
        @NotBlank(message = "Message role is required")
        String role,
        @NotBlank(message = "Message content is required")
        String content
) {}
