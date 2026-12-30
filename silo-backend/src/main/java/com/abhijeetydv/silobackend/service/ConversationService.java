package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.ChatResponse;
import com.abhijeetydv.silobackend.dto.Citation;
import com.abhijeetydv.silobackend.dto.ConversationDetailResponse;
import com.abhijeetydv.silobackend.dto.ConversationSummaryResponse;
import com.abhijeetydv.silobackend.dto.PersistedMessageResponse;
import com.abhijeetydv.silobackend.model.Conversation;
import com.abhijeetydv.silobackend.model.ConversationMessage;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * User-scoped persistent conversation and message management.
 */
@Service
@RequiredArgsConstructor
public class ConversationService {

    private static final int MAX_TITLE_LENGTH = 60;
    private static final TypeReference<List<Citation>> CITATION_LIST_TYPE = new TypeReference<>() {};

    private final ConversationRepository conversationRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public List<ConversationSummaryResponse> listForUser(String userEmail) {
        User user = requireUser(userEmail);
        return conversationRepository.findByUserIdOrderByUpdatedAtDesc(user.getId())
                .stream()
                .map(c -> new ConversationSummaryResponse(c.getId(), c.getTitle(), c.getCreatedAt(), c.getUpdatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ConversationDetailResponse getForUser(UUID conversationId, String userEmail) {
        User user = requireUser(userEmail);
        Conversation conversation = conversationRepository.findByIdAndUserId(conversationId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found"));

        List<PersistedMessageResponse> messages = conversation.getMessages().stream()
                .map(m -> new PersistedMessageResponse(
                        m.getId(),
                        m.getRole().name().toLowerCase(),
                        m.getContent(),
                        deserializeCitations(m.getCitationsJson()),
                        m.isInsufficientContext(),
                        m.getStatus(),
                        m.getCreatedAt()
                ))
                .toList();

        return new ConversationDetailResponse(
                conversation.getId(),
                conversation.getTitle(),
                conversation.getCreatedAt(),
                conversation.getUpdatedAt(),
                messages
        );
    }

    @Transactional
    public UUID resolveOrCreateConversation(UUID conversationId, String userEmail, String firstQuestion) {
        User user = requireUser(userEmail);
        if (conversationId != null) {
            Conversation existing = conversationRepository.findByIdAndUserId(conversationId, user.getId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found"));
            if (existing.isImmutable()) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Protected showcase conversation cannot be modified");
            }
            return existing.getId();
        }

        Conversation created = Conversation.builder()
                .user(user)
                .title(buildTitle(firstQuestion))
                .build();
        return conversationRepository.saveAndFlush(created).getId();
    }

    @Transactional
    public void saveTurn(UUID conversationId, String userEmail, String userContent, ChatResponse assistantResponse) {
        User user = requireUser(userEmail);
        Conversation conversation = conversationRepository.findByIdAndUserId(conversationId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found"));
        if (conversation.isImmutable()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Protected showcase conversation cannot be modified");
        }

        int nextSeq = conversation.getMessages().size();
        Instant now = Instant.now();

        ConversationMessage userMessage = ConversationMessage.builder()
                .conversation(conversation)
                .role(ConversationMessage.MessageRole.USER)
                .content(userContent)
                .insufficientContext(false)
                .sequenceNumber(nextSeq)
                .createdAt(now)
                .build();

        ConversationMessage assistantMessage = ConversationMessage.builder()
                .conversation(conversation)
                .role(ConversationMessage.MessageRole.ASSISTANT)
                .content(assistantResponse.answer())
                .citationsJson(serializeCitations(assistantResponse.citations()))
                .insufficientContext(assistantResponse.insufficientContext())
                .status(assistantResponse.status())
                .sequenceNumber(nextSeq + 1)
                .createdAt(now)
                .build();

        conversation.getMessages().add(userMessage);
        conversation.getMessages().add(assistantMessage);
        conversation.setUpdatedAt(now);
        conversationRepository.saveAndFlush(conversation);
    }

    static String buildTitle(String question) {
        if (question == null || question.isBlank()) {
            return "New Conversation";
        }
        String normalized = question.trim().replaceAll("\\s+", " ");
        if (normalized.length() <= MAX_TITLE_LENGTH) {
            return normalized;
        }
        return normalized.substring(0, MAX_TITLE_LENGTH - 3).trim() + "...";
    }

    private User requireUser(String userEmail) {
        if (userEmail == null || userEmail.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not authenticated");
        }
        return userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));
    }

    private String serializeCitations(List<Citation> citations) {
        if (citations == null || citations.isEmpty()) {
            return null;
        }
        List<Citation> refs = citations.stream()
                .map(c -> new Citation(c.chunkId(), c.fileName(), c.sectionTitle(), ""))
                .toList();
        try {
            return objectMapper.writeValueAsString(refs);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize citations", ex);
        }
    }

    private List<Citation> deserializeCitations(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, CITATION_LIST_TYPE);
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }
}
