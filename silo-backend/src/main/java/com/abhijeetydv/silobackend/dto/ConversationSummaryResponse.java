package com.abhijeetydv.silobackend.dto;

import java.time.Instant;
import java.util.UUID;

public record ConversationSummaryResponse(
        UUID id,
        String title,
        boolean isImmutable,
        Instant createdAt,
        Instant updatedAt
) {
    public ConversationSummaryResponse(
            UUID id,
            String title,
            Instant createdAt,
            Instant updatedAt
    ) {
        this(id, title, false, createdAt, updatedAt);
    }
}
