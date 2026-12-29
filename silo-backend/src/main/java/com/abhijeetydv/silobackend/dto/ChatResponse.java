package com.abhijeetydv.silobackend.dto;

import java.util.List;
import java.util.UUID;

public record ChatResponse(
        ResponseStatus status,
        String answer,
        List<Citation> citations,
        boolean insufficientContext,
        UUID conversationId
) {
    public ChatResponse(String answer, List<Citation> citations, boolean insufficientContext) {
        this(
                insufficientContext ? ResponseStatus.INSUFFICIENT_INFORMATION : ResponseStatus.ANSWERED,
                answer,
                citations,
                insufficientContext,
                null
        );
    }

    public ChatResponse(
            ResponseStatus status,
            String answer,
            List<Citation> citations,
            boolean insufficientContext) {
        this(status, answer, citations, insufficientContext, null);
    }
}
