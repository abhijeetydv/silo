package com.abhijeetydv.silobackend.dto;

import com.abhijeetydv.silobackend.model.DocumentRecord;

import java.time.Instant;
import java.util.UUID;

public record DocumentSummaryResponse(
        UUID id,
        String fileName,
        String defaultRole,
        int chunkCount,
        Instant createdAt
) {
    public static DocumentSummaryResponse from(DocumentRecord record) {
        return new DocumentSummaryResponse(
                record.getId(),
                record.getFileName(),
                record.getDefaultRole().getName(),
                record.getChunkCount(),
                record.getCreatedAt()
        );
    }
}
