package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.dto.ChatRequest;
import com.abhijeetydv.silobackend.dto.ChatResponse;
import com.abhijeetydv.silobackend.security.JwtService.JwtPrincipal;
import com.abhijeetydv.silobackend.service.ChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
        return ResponseEntity.ok(chatService.ask(request.question(), principal.email(), principal.role()));
    }
}
