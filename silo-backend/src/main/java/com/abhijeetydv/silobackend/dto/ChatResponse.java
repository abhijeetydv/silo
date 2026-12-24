package com.abhijeetydv.silobackend.dto;

import java.util.List;

public record ChatResponse(
        String answer,
        List<Citation> citations,
        boolean insufficientContext
) {}
