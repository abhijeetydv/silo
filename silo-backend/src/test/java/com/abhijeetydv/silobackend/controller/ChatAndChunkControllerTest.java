package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class ChatAndChunkControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ConversationRepository conversationRepository;

    @MockitoBean
    private VectorStore vectorStore;

    private MockMvc mockMvc;
    private String internToken;
    private String backendToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        jdbcTemplate.execute("DELETE FROM vector_store");
        conversationRepository.deleteAll();
        documentRepository.deleteAll();
        userRepository.deleteAll();
        ensureUser("intern@silo.dev", "INTERN");
        ensureUser("backend@silo.dev", "BACKEND");
        ensureUser("admin@silo.dev", "ADMIN");

        internToken = jwtService.generateToken("intern@silo.dev", "INTERN");
        backendToken = jwtService.generateToken("backend@silo.dev", "BACKEND");
        adminToken = jwtService.generateToken("admin@silo.dev", "ADMIN");
    }

    private void ensureUser(String email, String roleName) {
        if (userRepository.findByEmail(email).isEmpty()) {
            RoleEntity role = roleRepository.findByNameIgnoreCase(roleName).orElseThrow();
            userRepository.save(User.builder().email(email).password("hash").role(role).build());
        }
    }

    @Test
    void chatRequiresAuthAndReturnsInsufficientContextWhenEmpty() throws Exception {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"How do I reset prod DB?\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/chat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + internToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"How do I reset prod DB?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientContext").value(true))
                .andExpect(jsonPath("$.citations").isEmpty());
    }

    @Test
    void chunkInspectionBlocksIdorAcrossRoles() throws Exception {
        UUID chunkId = UUID.randomUUID();
        String metadataJson = """
                {"documentId":"%s","fileName":"prod.md","sectionTitle":"DB Reset","role":"ADMIN","chunkIndex":0}
                """.formatted(UUID.randomUUID());

        jdbcTemplate.update(
                "INSERT INTO vector_store (id, content, metadata) VALUES (?, ?, ?::jsonb)",
                chunkId,
                "DROP SCHEMA public CASCADE;",
                metadataJson);

        mockMvc.perform(get("/api/docs/chunks/" + chunkId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + internToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/docs/chunks/" + chunkId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + backendToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/docs/chunks/" + chunkId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chunkId").value(chunkId.toString()))
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.content").value("DROP SCHEMA public CASCADE;"));
    }
}
