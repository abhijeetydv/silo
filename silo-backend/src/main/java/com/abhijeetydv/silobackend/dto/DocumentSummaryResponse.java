package com.abhijeetydv.silobackend.dto;

import com.abhijeetydv.silobackend.model.DocumentRecord;
import com.abhijeetydv.silobackend.model.Role;

import java.time.Instant;
import java.util.UUID;

public record DocumentSummaryResponse(
        UUID id,
        String fileName,
        Role defaultRole,
        int chunkCount,
        Instant createdAt
) {
    public static DocumentSummaryResponse from(DocumentRecord record) {
        return new DocumentSummaryResponse(
                record.getId(),
                record.getFileName(),
                record.getDefaultRole(),
                record.getChunkCount(),
                record.getCreatedAt()
        );
    }
}
