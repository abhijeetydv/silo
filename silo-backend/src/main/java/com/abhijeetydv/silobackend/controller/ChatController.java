package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.dto.ChatRequest;
import com.abhijeetydv.silobackend.dto.ChatResponse;
import com.abhijeetydv.silobackend.security.JwtService.JwtPrincipal;
import com.abhijeetydv.silobackend.service.ChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Authenticated RAG Q&A endpoint. Role is always read from SecurityContextHolder.
 */
@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;

    @PostMapping
    public ResponseEntity<ChatResponse> chat(
            @Valid @RequestBody ChatRequest request,
            @AuthenticationPrincipal JwtPrincipal principal) {
        return ResponseEntity.ok(chatService.ask(
                request.question(), request.history(), request.conversationId(), principal.email(), principal.role()));
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(
            @Valid @RequestBody ChatRequest request,
            @AuthenticationPrincipal JwtPrincipal principal) {
        return chatService.streamAsk(
                request.question(), request.history(), request.conversationId(), principal.email(), principal.role());
    }
}
