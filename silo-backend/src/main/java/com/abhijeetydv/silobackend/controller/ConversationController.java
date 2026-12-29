package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.dto.ConversationDetailResponse;
import com.abhijeetydv.silobackend.dto.ConversationSummaryResponse;
import com.abhijeetydv.silobackend.security.JwtService.JwtPrincipal;
import com.abhijeetydv.silobackend.service.ConversationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Authenticated, owner-isolated conversation history endpoints.
 */
@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class ConversationController {

    private final ConversationService conversationService;

    @GetMapping
    public ResponseEntity<List<ConversationSummaryResponse>> list(
            @AuthenticationPrincipal JwtPrincipal principal) {
        return ResponseEntity.ok(conversationService.listForUser(principal.email()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ConversationDetailResponse> get(
            @PathVariable UUID id,
            @AuthenticationPrincipal JwtPrincipal principal) {
        return ResponseEntity.ok(conversationService.getForUser(id, principal.email()));
    }
}
