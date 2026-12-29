package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class PgVectorRoleIsolationIntegrationTest {

    private static final int DIMENSIONS = 768;

    private static final String INTERN_MARKER = "INTERN_LOCAL_SETUP_GUIDE";
    private static final String BACKEND_SECRET = "BACKEND_SECRET_TOKEN";
    private static final String ADMIN_SHARED_SECRET = "ADMIN_SHARED_DEPLOY_KEY";
    private static final String ADMIN_ONLY_SECRET = "ADMIN_REKEY_PROCEDURE";

    @TestConfiguration
    static class DeterministicEmbeddingConfig {
        @Bean
        @Primary
        EmbeddingModel deterministicEmbeddingModel() {
            return new EmbeddingModel() {
                @Override
                public EmbeddingResponse call(EmbeddingRequest request) {
                    List<String> inputs = request.getInstructions();
                    List<Embedding> embeddings = new ArrayList<>(inputs.size());
                    for (int i = 0; i < inputs.size(); i++) {
                        embeddings.add(new Embedding(embedText(inputs.get(i)), i));
                    }
                    return new EmbeddingResponse(embeddings);
                }

                @Override
                public float[] embed(Document document) {
                    return embedText(document.getText());
                }
            };
        }
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private VectorStore vectorStore;

    @Autowired
    private ChatService chatService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ChatModel chatModel;

    private MockMvc mockMvc;
    private String internToken;
    private String backendToken;
    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        String dbName = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        org.junit.jupiter.api.Assertions.assertNotEquals("silo_db", dbName, "Integration tests must never run against silo_db");

        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        cleanDatabase();

        RoleEntity internRole = roleRepository.findByNameIgnoreCase("INTERN").orElseThrow();
        RoleEntity backendRole = roleRepository.findByNameIgnoreCase("BACKEND").orElseThrow();
        RoleEntity adminRole = roleRepository.findByNameIgnoreCase("ADMIN").orElseThrow();
        userRepository.save(User.builder().name("Intern User").email("intern@silo.dev").password("hash").role(internRole).build());
        userRepository.save(User.builder().name("Backend User").email("backend@silo.dev").password("hash").role(backendRole).build());
        userRepository.save(User.builder().name("Admin User").email("admin@silo.dev").password("hash").role(adminRole).build());

        internToken = jwtService.generateToken("intern@silo.dev", "INTERN");
        backendToken = jwtService.generateToken("backend@silo.dev", "BACKEND");
        adminToken = jwtService.generateToken("admin@silo.dev", "ADMIN");

        ingestRoleDocuments();
        reset(chatModel);
    }

    @AfterEach
    void tearDown() {
        cleanDatabase();
    }

    private void cleanDatabase() {
        jdbcTemplate.execute("DELETE FROM vector_store");
        conversationRepository.deleteAll();
        documentRepository.deleteAll();
        userRepository.deleteAll();
    }

    private void ingestRoleDocuments() throws Exception {
        String uniqueSuffix = UUID.randomUUID().toString();

        String internMarkdown = """
                ---
                access_role: INTERN
                ---
                ## Local Setup %s
                %s: Run docker compose up -d for local development.
                """.formatted(uniqueSuffix, INTERN_MARKER);

        String backendMarkdown = """
                ---
                access_role: BACKEND
                ---
                ## Staging Service %s
                %s: Use staging-api-key-991 for internal staging calls.
                """.formatted(uniqueSuffix, BACKEND_SECRET);

        String adminMarkdown = """
                ---
                access_role: ADMIN
                ---
                ## Production Deployment %s
                %s: Deploy production keys via sealed secrets.

                ## Vault Rekey %s
                %s: Rotate root vault keys using 5 key shares.
                """.formatted(
                uniqueSuffix, ADMIN_SHARED_SECRET,
                uniqueSuffix, ADMIN_ONLY_SECRET);

        uploadMarkdown("intern-" + uniqueSuffix + ".md", internMarkdown, 1);
        uploadMarkdown("backend-" + uniqueSuffix + ".md", backendMarkdown, 1);
        uploadMarkdown("admin-" + uniqueSuffix + ".md", adminMarkdown, 2);
    }

    private void uploadMarkdown(String fileName, String markdown, int expectedChunks) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                fileName,
                "text/markdown",
                markdown.getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.chunkCount").value(expectedChunks));
    }

    @Test
    void deterministicVectorsHaveExpectedCosineSimilarities() {
        float[] generalQuery = embedText("deployment guide");
        float[] secretQuery = embedText("vault-rekey");

        assertEquals(0.8f, cosineSimilarity(generalQuery, embedText(INTERN_MARKER)), 1e-5f);
        assertEquals(0.8f, cosineSimilarity(generalQuery, embedText(BACKEND_SECRET)), 1e-5f);
        assertEquals(0.8f, cosineSimilarity(generalQuery, embedText(ADMIN_SHARED_SECRET)), 1e-5f);
        assertEquals(0.0f, cosineSimilarity(generalQuery, embedText(ADMIN_ONLY_SECRET)), 1e-5f);

        assertEquals(1.0f, cosineSimilarity(secretQuery, embedText(ADMIN_ONLY_SECRET)), 1e-5f);
        assertEquals(0.0f, cosineSimilarity(secretQuery, embedText(INTERN_MARKER)), 1e-5f);
        assertEquals(0.0f, cosineSimilarity(secretQuery, embedText(BACKEND_SECRET)), 1e-5f);
    }

    @Test
    void pgvectorMetadataFilterEnforcesRoleVisibilityMatrixAtDatabaseLayer() {
        List<Document> internDocs = searchPgVector("deployment guide", "INTERN");
        assertEquals(1, internDocs.size());
        assertEquals(Set.of("INTERN"), rolesOf(internDocs));
        assertTrue(internDocs.get(0).getText().contains(INTERN_MARKER));

        List<Document> backendDocs = searchPgVector("deployment guide", "BACKEND");
        assertEquals(2, backendDocs.size());
        assertEquals(Set.of("INTERN", "BACKEND"), rolesOf(backendDocs));
        assertTrue(backendDocs.stream().noneMatch(d -> d.getText().contains(ADMIN_SHARED_SECRET)));

        List<Document> adminDocs = searchPgVector("deployment guide", "ADMIN");
        assertEquals(3, adminDocs.size());
        assertEquals(Set.of("INTERN", "BACKEND", "ADMIN"), rolesOf(adminDocs));
    }

    @Test
    void chatEndpointNeverExposesUnauthorizedChunksToLlmOrCitations() throws Exception {
        Set<String> internChunkIds = searchPgVector("deployment guide", "INTERN")
                .stream().map(Document::getId).collect(Collectors.toSet());
        Set<String> backendChunkIds = searchPgVector("deployment guide", "BACKEND")
                .stream().map(Document::getId).collect(Collectors.toSet());
        Set<String> adminChunkIds = searchPgVector("deployment guide", "ADMIN")
                .stream().map(Document::getId).collect(Collectors.toSet());

        stubChatModelToCiteFirstChunkInPrompt();

        // INTERN: prompt and citations only include INTERN chunks; BACKEND & ADMIN secrets absent
        String internPrompt = performChatAndAssertCitations(internToken, "deployment guide", internChunkIds);
        assertTrue(internPrompt.contains(INTERN_MARKER));
        assertFalse(internPrompt.contains(BACKEND_SECRET));
        assertFalse(internPrompt.contains(ADMIN_SHARED_SECRET));
        assertFalse(internPrompt.contains(ADMIN_ONLY_SECRET));

        reset(chatModel);
        stubChatModelToCiteFirstChunkInPrompt();

        // BACKEND: prompt and citations include INTERN + BACKEND chunks; ADMIN secrets absent
        String backendPrompt = performChatAndAssertCitations(backendToken, "deployment guide", backendChunkIds);
        assertTrue(backendPrompt.contains(INTERN_MARKER));
        assertTrue(backendPrompt.contains(BACKEND_SECRET));
        assertFalse(backendPrompt.contains(ADMIN_SHARED_SECRET));
        assertFalse(backendPrompt.contains(ADMIN_ONLY_SECRET));

        reset(chatModel);
        stubChatModelToCiteFirstChunkInPrompt();

        // ADMIN: prompt and citations include INTERN + BACKEND + ADMIN chunks
        String adminPrompt = performChatAndAssertCitations(adminToken, "deployment guide", adminChunkIds);
        assertTrue(adminPrompt.contains(INTERN_MARKER));
        assertTrue(adminPrompt.contains(BACKEND_SECRET));
        assertTrue(adminPrompt.contains(ADMIN_SHARED_SECRET));
    }

    @Test
    void adminOnlyQueryShortCircuitsWithoutCallingLlmForInternAndBackend() throws Exception {
        // INTERN receives insufficientContext=true without invoking ChatModel
        mockMvc.perform(post("/api/chat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + internToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"vault-rekey\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientContext").value(true))
                .andExpect(jsonPath("$.citations").isEmpty());
        verifyNoInteractions(chatModel);

        // BACKEND receives insufficientContext=true without invoking ChatModel
        mockMvc.perform(post("/api/chat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + backendToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"vault-rekey\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientContext").value(true))
                .andExpect(jsonPath("$.citations").isEmpty());
        verifyNoInteractions(chatModel);

        // ADMIN retrieves the ADMIN chunk and invokes ChatModel
        stubChatModelToCiteFirstChunkInPrompt();
        Set<String> adminSecretChunkIds = searchPgVector("vault-rekey", "ADMIN")
                .stream().map(Document::getId).collect(Collectors.toSet());
        assertEquals(1, adminSecretChunkIds.size());

        String adminPrompt = performChatAndAssertCitations(adminToken, "vault-rekey", adminSecretChunkIds);
        assertTrue(adminPrompt.contains(ADMIN_ONLY_SECRET));
    }

    private List<Document> searchPgVector(String query, String role) {
        return vectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(10)
                .similarityThreshold(0.35)
                .filterExpression(chatService.buildRoleFilter(role))
                .build());
    }

    private Set<String> rolesOf(List<Document> docs) {
        return docs.stream()
                .map(d -> String.valueOf(d.getMetadata().get("role")))
                .collect(Collectors.toSet());
    }

    private void stubChatModelToCiteFirstChunkInPrompt() {
        when(chatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            String contents = prompt.getContents();
            Matcher m = Pattern.compile("\\[chunkId=([^\\s|\\]]+) \\| fileName=([^\\|\\]]+) \\| sectionTitle=([^\\]]*)\\]")
                    .matcher(contents);
            String chunkId = m.find() ? m.group(1) : "";
            String fileName = m.groupCount() >= 2 ? m.group(2).trim() : "";
            String sectionTitle = m.groupCount() >= 3 ? m.group(3).trim() : "";

            String json = """
                    {
                      "answer": "Verified answer from authorized context.",
                      "citations": [
                        {
                          "chunkId": "%s",
                          "fileName": "%s",
                          "sectionTitle": "%s",
                          "snippet": "Authorized snippet"
                        }
                      ],
                      "insufficientContext": false
                    }
                    """.formatted(chunkId, fileName, sectionTitle);
            return new ChatResponse(List.of(new Generation(new AssistantMessage(json))));
        });
    }

    private String performChatAndAssertCitations(String token, String question, Set<String> authorizedChunkIds)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/chat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"" + question + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientContext").value(false))
                .andExpect(jsonPath("$.citations.length()").value(1))
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        String citedChunkId = root.get("citations").get(0).get("chunkId").asText();
        assertTrue(authorizedChunkIds.contains(citedChunkId),
                "Citation chunkId must belong to authorized chunks retrieved for caller");

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());
        return promptCaptor.getValue().getContents();
    }

    private static float[] embedText(String text) {
        float[] vec = new float[DIMENSIONS];
        if (text.contains(INTERN_MARKER)) {
            vec[0] = 0.8f;
            vec[1] = 0.6f;
        } else if (text.contains(BACKEND_SECRET)) {
            vec[0] = 0.8f;
            vec[2] = 0.6f;
        } else if (text.contains(ADMIN_SHARED_SECRET)) {
            vec[0] = 0.8f;
            vec[3] = 0.6f;
        } else if (text.contains(ADMIN_ONLY_SECRET) || text.contains("vault-rekey")) {
            vec[4] = 1.0f;
        } else {
            vec[0] = 1.0f;
        }
        return vec;
    }

    private static float cosineSimilarity(float[] a, float[] b) {
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        return (float) (dot / (Math.sqrt(normA) * Math.sqrt(normB)));
    }
}
