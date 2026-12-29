package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.dto.ChatResponse;
import com.abhijeetydv.silobackend.dto.Citation;
import com.abhijeetydv.silobackend.dto.ResponseStatus;
import com.abhijeetydv.silobackend.model.Conversation;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtAuthFilter;
import com.abhijeetydv.silobackend.security.JwtService;
import com.abhijeetydv.silobackend.security.SecurityConfig;
import com.abhijeetydv.silobackend.service.ConversationService;
import com.abhijeetydv.silobackend.service.DocumentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({ConversationController.class, DocumentController.class})
@Import({SecurityConfig.class, JwtAuthFilter.class, JwtService.class, ConversationService.class})
@TestPropertySource(properties = {
        "app.jwt.secret=test-only-hs256-secret-key-at-least-32-bytes-long",
        "app.jwt.expiration-ms=86400000"
})
class ConversationPersistenceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ConversationService conversationService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private ConversationRepository conversationRepository;

    @MockitoBean
    private DocumentService documentService;

    private final Map<UUID, Conversation> store = new ConcurrentHashMap<>();
    private User alice;
    private User bob;

    @BeforeEach
    void setUp() {
        store.clear();
        RoleEntity internRole = RoleEntity.builder()
                .id(1L).name("INTERN").displayName("Intern").active(true).isAdmin(false).build();
        RoleEntity backendRole = RoleEntity.builder()
                .id(2L).name("BACKEND").displayName("Backend").active(true).isAdmin(false).build();
        alice = User.builder().id(10L).name("Alice").email("alice@silo.dev").role(internRole).tokenVersion(0).build();
        bob = User.builder().id(20L).name("Bob").email("bob@silo.dev").role(backendRole).tokenVersion(0).build();

        when(userRepository.findByEmail("alice@silo.dev")).thenReturn(Optional.of(alice));
        when(userRepository.findByEmail("bob@silo.dev")).thenReturn(Optional.of(bob));

        when(conversationRepository.saveAndFlush(any(Conversation.class))).thenAnswer(inv -> {
            Conversation c = inv.getArgument(0);
            if (c.getId() == null) {
                c.setId(UUID.randomUUID());
            }
            Instant now = Instant.now();
            if (c.getCreatedAt() == null) {
                c.setCreatedAt(now);
            }
            if (c.getUpdatedAt() == null) {
                c.setUpdatedAt(c.getCreatedAt());
            }
            if (c.getMessages() == null) {
                c.setMessages(new ArrayList<>());
            }
            store.put(c.getId(), c);
            return c;
        });

        when(conversationRepository.findByUserIdOrderByUpdatedAtDesc(anyLong())).thenAnswer(inv -> {
            Long uid = inv.getArgument(0);
            return store.values().stream()
                    .filter(c -> c.getUser().getId().equals(uid))
                    .sorted(Comparator.comparing(Conversation::getUpdatedAt).reversed())
                    .toList();
        });

        when(conversationRepository.findByIdAndUserId(any(UUID.class), anyLong())).thenAnswer(inv -> {
            UUID id = inv.getArgument(0);
            Long uid = inv.getArgument(1);
            Conversation c = store.get(id);
            return (c != null && c.getUser().getId().equals(uid)) ? Optional.of(c) : Optional.empty();
        });
    }

    @Test
    void createsPersistsOrdersAndIsolatesConversationsAndEnforcesCitationAuthorization() throws Exception {
        String aliceJwt = jwtService.generateToken("alice@silo.dev", "INTERN", 0);
        String bobJwt = jwtService.generateToken("bob@silo.dev", "BACKEND", 0);

        UUID convId = conversationService.resolveOrCreateConversation(
                null, "alice@silo.dev", "Can you tell me about the Redis implementation?");
        UUID chunkId = UUID.randomUUID();
        conversationService.saveTurn(
                convId,
                "alice@silo.dev",
                "Can you tell me about the Redis implementation?",
                new ChatResponse(
                        ResponseStatus.ANSWERED,
                        "Redis is used for caching.",
                        List.of(new Citation(chunkId.toString(), "redis-errors.md", "Overview", "Redis cache")),
                        false,
                        convId));
        conversationService.saveTurn(
                convId,
                "alice@silo.dev",
                "What about the TTL?",
                new ChatResponse(ResponseStatus.ANSWERED, "Session TTL is 15m.", List.of(), false, convId));

        // Alice lists and reopens her conversation with ordered messages
        mockMvc.perform(get("/api/conversations")
                        .header("Authorization", "Bearer " + aliceJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(convId.toString()))
                .andExpect(jsonPath("$[0].title").value("Can you tell me about the Redis implementation?"));

        mockMvc.perform(get("/api/conversations/" + convId)
                        .header("Authorization", "Bearer " + aliceJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages", hasSize(4)))
                .andExpect(jsonPath("$.messages[0].role").value("user"))
                .andExpect(jsonPath("$.messages[0].content").value("Can you tell me about the Redis implementation?"))
                .andExpect(jsonPath("$.messages[1].role").value("assistant"))
                .andExpect(jsonPath("$.messages[1].citations[0].chunkId").value(chunkId.toString()))
                .andExpect(jsonPath("$.messages[2].role").value("user"))
                .andExpect(jsonPath("$.messages[2].content").value("What about the TTL?"))
                .andExpect(jsonPath("$.messages[3].role").value("assistant"))
                .andExpect(jsonPath("$.messages[3].content").value("Session TTL is 15m."));

        // Bob cannot list, read, continue, or delete Alice's conversation
        mockMvc.perform(get("/api/conversations")
                        .header("Authorization", "Bearer " + bobJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/conversations/" + convId)
                        .header("Authorization", "Bearer " + bobJwt))
                .andExpect(status().isNotFound());

        ResponseStatusException continueEx = assertThrows(ResponseStatusException.class,
                () -> conversationService.resolveOrCreateConversation(convId, "bob@silo.dev", "Follow-up"));
        assertEquals(HttpStatus.NOT_FOUND, continueEx.getStatusCode());

        // Reopened citations still enforce live DocumentService role authorization
        when(documentService.getChunkById(chunkId, "INTERN"))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied"));
        mockMvc.perform(get("/api/docs/chunks/" + chunkId)
                        .header("Authorization", "Bearer " + aliceJwt))
                .andExpect(status().isForbidden());
    }
}
