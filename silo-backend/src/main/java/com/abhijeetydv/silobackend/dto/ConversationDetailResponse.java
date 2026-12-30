package com.abhijeetydv.silobackend.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ConversationDetailResponse(
        UUID id,
        String title,
        boolean isImmutable,
        Instant createdAt,
        Instant updatedAt,
        List<PersistedMessageResponse> messages
) {
    public ConversationDetailResponse(
            UUID id,
            String title,
            Instant createdAt,
            Instant updatedAt,
            List<PersistedMessageResponse> messages
    ) {
        this(id, title, false, createdAt, updatedAt, messages);
    }
}
