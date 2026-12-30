package com.abhijeetydv.silobackend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record ChatRequest(
        @NotBlank
        @Size(max = 2000, message = "Question must be at most 2000 characters")
        String question,
        @Size(max = 6, message = "Conversation history must contain at most 6 messages")
        List<@Valid ChatMessage> history,
        UUID conversationId
) {
    public ChatRequest(String question) {
        this(question, List.of(), null);
    }

    public ChatRequest(String question, List<ChatMessage> history) {
        this(question, history, null);
    }
}
