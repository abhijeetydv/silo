package com.abhijeetydv.silobackend.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PersistedMessageResponse(
        UUID id,
        String role,
        String content,
        List<Citation> citations,
        boolean insufficientContext,
        ResponseStatus status,
        Instant createdAt
) {}
