package com.abhijeetydv.silobackend.dto;

public record ChunkDetailResponse(
        String chunkId,
        String documentId,
        String fileName,
        String sectionTitle,
        String role,
        Integer chunkIndex,
        String content
) {}
