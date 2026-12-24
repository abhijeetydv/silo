package com.abhijeetydv.silobackend.dto;

public record Citation(
        String chunkId,
        String fileName,
        String sectionTitle,
        String snippet
) {}
