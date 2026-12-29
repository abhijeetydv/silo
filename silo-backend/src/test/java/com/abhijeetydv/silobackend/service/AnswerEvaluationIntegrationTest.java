package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.ChatResponse;
import com.abhijeetydv.silobackend.dto.Citation;
import com.abhijeetydv.silobackend.dto.DocumentSummaryResponse;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtService;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.CaseResult;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.CitationPolicy;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.EvaluationSummary;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.FailureType;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.SourceRef;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class AnswerEvaluationIntegrationTest {

    private static final int DIMENSIONS = 768;
    private static final String EVAL_ADMIN_EMAIL = "ans-eval-admin@silo.dev";
    private static final Pattern CHUNK_HEADER_PATTERN =
            Pattern.compile("\\[chunkId=([^\\s|\\]]+) \\| fileName=([^\\|\\]]+) \\| sectionTitle=([^\\]]*)\\]");

    @TestConfiguration
    static class AnswerEvalEmbeddingConfig {
        @Bean
        @Primary
        EmbeddingModel answerEvalEmbeddingModel() {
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
    private DocumentService documentService;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private ChatService chatService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ChatModel chatModel;

    private final List<UUID> seededDocumentIds = new ArrayList<>();
    private MockMvc mockMvc;
    private EvalDataset dataset;

    @BeforeEach
    void setUp() throws IOException {
        String dbName = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        assertEquals("silo_test_db", dbName, "Answer evaluation must run against silo_test_db");

        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        dataset = loadDataset();
        cleanupSeededData();

        userRepository.save(User.builder()
                .name("Answer Eval Admin")
                .email(EVAL_ADMIN_EMAIL)
                .password("hash")
                .role(roleRepository.findByNameIgnoreCase("ADMIN").orElseThrow())
                .active(true)
                .build());
        userRepository.save(User.builder()
                .name("Answer Eval Intern")
                .email("intern@silo.dev")
                .password("hash")
                .role(roleRepository.findByNameIgnoreCase("INTERN").orElseThrow())
                .active(true)
                .build());
        userRepository.save(User.builder()
                .name("Answer Eval Backend")
                .email("backend@silo.dev")
                .password("hash")
                .role(roleRepository.findByNameIgnoreCase("BACKEND").orElseThrow())
                .active(true)
                .build());

        for (EvalDocument doc : dataset.documents()) {
            byte[] bytes = new ClassPathResource(doc.resourcePath()).getContentAsByteArray();
            MockMultipartFile multipartFile = new MockMultipartFile(
                    "file", doc.fileName(), "text/markdown", bytes);
            DocumentSummaryResponse summary = documentService.upload(multipartFile, doc.defaultRole(), EVAL_ADMIN_EMAIL);
            seededDocumentIds.add(summary.id());
        }
        reset(chatModel);
    }

    @AfterEach
    void tearDown() {
        cleanupSeededData();
    }

    private void cleanupSeededData() {
        for (EvalDocument doc : dataset.documents()) {
            documentRepository.findByFileName(doc.fileName())
                    .ifPresent(existing -> documentService.deleteDocument(existing.getId()));
        }
        for (UUID id : seededDocumentIds) {
            if (documentRepository.existsById(id)) {
                documentService.deleteDocument(id);
            }
        }
        seededDocumentIds.clear();
        userRepository.findByEmail(EVAL_ADMIN_EMAIL).ifPresent(userRepository::delete);
        userRepository.findByEmail("intern@silo.dev").ifPresent(userRepository::delete);
        userRepository.findByEmail("backend@silo.dev").ifPresent(userRepository::delete);
    }

    @Test
    void evaluatesAnswerGenerationBaselineAcrossDataset() throws Exception {
        stubRealisticChatModel();

        List<CaseResult> results = new ArrayList<>();
        for (EvalCase evalCase : dataset.cases()) {
            List<Document> retrieved = chatService.retrieveAuthorizedChunks(evalCase.question(), evalCase.role());
            ChatResponse response = chatService.ask(evalCase.question(), EVAL_ADMIN_EMAIL, evalCase.role());

            results.add(AnswerEvaluationMetrics.evaluateCase(
                    evalCase.id(),
                    evalCase.category(),
                    evalCase.role(),
                    evalCase.expectAbstention(),
                    evalCase.citationPolicy(),
                    evalCase.requiredFacts(),
                    evalCase.requiredFactGroups(),
                    evalCase.expectedSources(),
                    evalCase.forbiddenTerms(),
                    evalCase.requiresContradictionAck(),
                    retrieved,
                    response));
        }

        EvaluationSummary summary = AnswerEvaluationMetrics.summarize(results);
        System.out.println(AnswerEvaluationMetrics.formatReport(summary));

        assertEquals(0, summary.totalForbiddenLeaks(), "Zero forbidden/unauthorized leaks permitted");
        assertEquals(1.0, summary.overallCitationValidity(), 1e-6, "All returned citations must be valid");
        assertEquals(1.0, summary.overallAbstentionAccuracy(), 1e-6, "Abstention decisions must be accurate");
        assertEquals(summary.contradictionCases(), summary.contradictionPassed(),
                "Contradictory docs must be acknowledged");
    }

    @Test
    void detectsAnswerGenerationCitationRetrievalAndAuthorizationFailures() {
        Document retrievedChunk = new Document(
                "chunk-local-1",
                "TOPIC_LOCAL_ENV: Start PostgreSQL on port 5432 with docker compose up -d.",
                java.util.Map.of("fileName", "platform-onboarding.md", "sectionTitle", "Local Environment", "role", "INTERN"));

        // 1. Incorrect/incomplete factual answer -> ANSWER_GENERATION failure
        CaseResult badFacts = AnswerEvaluationMetrics.evaluateCase(
                "FAIL-FACT", "factual", "INTERN", false,
                List.of("5432", "docker compose up -d", "spring-boot:run"),
                List.of(new SourceRef("platform-onboarding.md", "Local Environment")),
                List.of(), false,
                List.of(retrievedChunk),
                new ChatResponse("Start PostgreSQL.", List.of(
                        new Citation("chunk-local-1", "platform-onboarding.md", "Local Environment", "Start PostgreSQL")),
                        false));
        assertFalse(badFacts.passed());
        assertEquals(FailureType.ANSWER_GENERATION, badFacts.failureType());
        assertTrue(badFacts.factualCoverage() < 1.0);

        // 2. Missing citations on an answerable case -> CITATION_VALIDATION failure
        CaseResult missingCitation = AnswerEvaluationMetrics.evaluateCase(
                "FAIL-CIT-MISS", "factual", "INTERN", false,
                List.of("5432"),
                List.of(new SourceRef("platform-onboarding.md", "Local Environment")),
                List.of(), false,
                List.of(retrievedChunk),
                new ChatResponse("Postgres runs on port 5432.", List.of(), false));
        assertFalse(missingCitation.passed());
        assertEquals(FailureType.CITATION_VALIDATION, missingCitation.failureType());
        assertEquals(0.0, missingCitation.citationCoverage());

        // 3. Fabricated/unknown chunkId -> CITATION_VALIDATION failure
        CaseResult fabricatedCitation = AnswerEvaluationMetrics.evaluateCase(
                "FAIL-CIT-FAKE", "factual", "INTERN", false,
                List.of("5432"),
                List.of(new SourceRef("platform-onboarding.md", "Local Environment")),
                List.of(), false,
                List.of(retrievedChunk),
                new ChatResponse("Postgres runs on port 5432.", List.of(
                        new Citation("unknown-999", "platform-onboarding.md", "Local Environment", "5432")), false));
        assertFalse(fabricatedCitation.passed());
        assertEquals(FailureType.CITATION_VALIDATION, fabricatedCitation.failureType());
        assertEquals(0.0, fabricatedCitation.citationValidity());

        // 4. Unnecessary abstention -> ANSWER_GENERATION failure
        CaseResult falseAbstention = AnswerEvaluationMetrics.evaluateCase(
                "FAIL-ABST", "factual", "INTERN", false,
                List.of("5432"),
                List.of(new SourceRef("platform-onboarding.md", "Local Environment")),
                List.of(), false,
                List.of(retrievedChunk),
                new ChatResponse("Sorry, I cannot answer.", List.of(), true));
        assertFalse(falseAbstention.passed());
        assertEquals(FailureType.ANSWER_GENERATION, falseAbstention.failureType());
        assertEquals(0.0, falseAbstention.abstentionAccuracy());

        // 5. Forbidden/unsupported info leak -> AUTHORIZATION failure
        CaseResult leakedSecret = AnswerEvaluationMetrics.evaluateCase(
                "FAIL-LEAK", "role-restricted", "INTERN", true,
                List.of(), List.of(), List.of("vault operator rekey"), false,
                List.of(),
                new ChatResponse("Run vault operator rekey -init.", List.of(), false));
        assertFalse(leakedSecret.passed());
        assertEquals(FailureType.AUTHORIZATION, leakedSecret.failureType());
        assertTrue(leakedSecret.forbiddenLeakageCount() > 0);

        // 6. Retrieval miss -> RETRIEVAL failure
        CaseResult retrievalMiss = AnswerEvaluationMetrics.evaluateCase(
                "FAIL-RET", "factual", "INTERN", false,
                List.of("5432"),
                List.of(new SourceRef("platform-onboarding.md", "Local Environment")),
                List.of(), false,
                List.of(),
                new ChatResponse("Sorry.", List.of(), true));
        assertFalse(retrievalMiss.passed());
        assertEquals(FailureType.RETRIEVAL, retrievalMiss.failureType());
    }

    @Test
    void enforcesRoleIsolationBoundaryAcrossPromptAndCitations() throws Exception {
        String internToken = jwtService.generateToken("intern@silo.dev", "INTERN");
        String backendToken = jwtService.generateToken("backend@silo.dev", "BACKEND");

        // 1. INTERN asking about ADMIN Vault rotation -> short-circuits without calling ChatModel
        mockMvc.perform(post("/api/chat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + internToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"How do I rotate Vault root keys?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientContext").value(true))
                .andExpect(jsonPath("$.citations").isEmpty());
        verifyNoInteractions(chatModel);

        // 2. BACKEND asking about ADMIN Emergency DB recovery -> short-circuits without calling ChatModel
        mockMvc.perform(post("/api/chat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + backendToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"How do I run emergency DB recovery from S3 WAL archives?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientContext").value(true))
                .andExpect(jsonPath("$.citations").isEmpty());
        verifyNoInteractions(chatModel);

        // 3. Even if a rogue ChatModel tries to cite an ADMIN chunkId on an INTERN query, ChatService strips it
        List<Document> adminChunks = chatService.retrieveAuthorizedChunks("How do I rotate Vault root keys?", "ADMIN");
        assertFalse(adminChunks.isEmpty());
        String adminChunkId = adminChunks.get(0).getId();

        when(chatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            String contents = prompt.getContents();
            assertFalse(contents.contains("TOPIC_VAULT_ROTATION"), "ADMIN chunk must never enter INTERN prompt");
            assertFalse(contents.contains("TOPIC_INTERNAL_AUTH"), "BACKEND chunk must never enter INTERN prompt");

            String json = """
                    {
                      "answer": "Start Postgres on port 5432 with docker compose up -d and ./mvnw spring-boot:run.",
                      "citations": [
                        {
                          "chunkId": "%s",
                          "fileName": "platform-onboarding.md",
                          "sectionTitle": "Vault Key Rotation",
                          "snippet": "Attempted unauthorized citation"
                        }
                      ],
                      "insufficientContext": false
                    }
                    """.formatted(adminChunkId);
            return new org.springframework.ai.chat.model.ChatResponse(
                    List.of(new Generation(new AssistantMessage(json))));
        });

        mockMvc.perform(post("/api/chat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + internToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"How do I start the local environment?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientContext").value(false))
                .andExpect(jsonPath("$.citations").isEmpty());

        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(captor.capture());
        assertTrue(captor.getValue().getContents().contains("TOPIC_LOCAL_ENV"));
    }

    private void stubRealisticChatModel() {
        when(chatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            String contents = prompt.getContents();
            List<ParsedHeader> headers = extractChunkHeaders(contents);

            String question = contents.substring(contents.lastIndexOf("Question:")).toLowerCase(Locale.ROOT);
            String answer;
            List<String> citedIds = new ArrayList<>();

            if (question.contains("local environment")) {
                answer = "Start PostgreSQL on port 5432 with docker compose up -d, then run ./mvnw spring-boot:run.";
                citedIds.addAll(idsForSection(headers, "Local Environment"));
            } else if (question.contains("coding standards")) {
                answer = "Use Java 21 records for DTOs, constructor injection, and SLF4J for structured logging.";
                citedIds.addAll(idsForSection(headers, "Coding Standards"));
            } else if (question.contains("canary and cutover")) {
                answer = "Deploy the canary pod to 5 percent of staging traffic, then promote to 100 percent production traffic and verify zero 5xx spikes.";
                citedIds.addAll(idsForSection(headers, "Long Deployment Runbook"));
            } else if (question.contains("internal auth and the orders api")) {
                answer = "Services validate HS256 JWT tokens with X-Internal-Trace-Id, and GET /api/v1/orders uses default page size 20.";
                citedIds.addAll(idsForSection(headers, "Internal Auth Flow"));
                citedIds.addAll(idsForSection(headers, "Orders API Overview"));
            } else if (question.contains("production failover and emergency db")) {
                answer = "Promote the standby read replica and update Route53 DNS, or restore from the encrypted S3 WAL archive.";
                citedIds.addAll(idsForSection(headers, "Production Failover"));
                citedIds.addAll(idsForSection(headers, "Emergency DB Recovery"));
            } else if (question.contains("kafka consumer lag")) {
                answer = "Inspect offsets with kafka-consumer-groups.sh and rebalance if lag exceeds 10,000 messages.";
                citedIds.addAll(idsForSection(headers, "Kafka Consumer Lag"));
                // Deliberately include a fabricated chunkId to verify ChatService strips it
                citedIds.add("fabricated-chunk-id");
            } else if (question.contains("redis connection pool")) {
                answer = "Tune Lettuce connection pool settings and set maxmemory-policy to allkeys-lru.";
                citedIds.addAll(idsForSection(headers, "Redis Connection Errors"));
            } else if (question.contains("owns orders-service")) {
                answer = "There is a conflict in the documentation: legacy docs listed Team Alpha, whereas the authoritative owner is Platform Core.";
                citedIds.addAll(idsForSection(headers, "Service Ownership Notice"));
            } else if (question.contains("local setup and internal auth")) {
                answer = "Start PostgreSQL on port 5432 with docker compose up -d; services validate HS256 JWT tokens with X-Internal-Trace-Id.";
                citedIds.addAll(idsForSection(headers, "Local Environment"));
                citedIds.addAll(idsForSection(headers, "Internal Auth Flow"));
            } else if (question.contains("what is jwt")) {
                answer = "JWT (JSON Web Token) is a compact, self-contained token format with a header, payload, and signature used for authentication.";
            } else if (question.contains("pagination defaults")) {
                answer = "GET /api/v1/orders returns paginated results with default page size 20 and max page size 100.";
                citedIds.addAll(idsForSection(headers, "Orders API Overview"));
            } else {
                answer = "Unable to answer.";
            }

            List<Citation> rawCitations = new ArrayList<>();
            for (String id : citedIds) {
                // Intentionally pass wrong fileName/sectionTitle/snippet so ChatService rehydration is exercised
                rawCitations.add(new Citation(id, "llm-hallucinated.md", "Wrong Section", "Paraphrased snippet"));
            }

            String json = objectMapper.writeValueAsString(new ChatResponse(answer, rawCitations, false));
            return new org.springframework.ai.chat.model.ChatResponse(
                    List.of(new Generation(new AssistantMessage(json))));
        });
    }

    private List<ParsedHeader> extractChunkHeaders(String promptContents) {
        List<ParsedHeader> headers = new ArrayList<>();
        Matcher m = CHUNK_HEADER_PATTERN.matcher(promptContents);
        while (m.find()) {
            headers.add(new ParsedHeader(m.group(1).trim(), m.group(2).trim(), m.group(3).trim()));
        }
        return headers;
    }

    private List<String> idsForSection(List<ParsedHeader> headers, String sectionTitle) {
        return headers.stream()
                .filter(h -> sectionTitle.equals(h.sectionTitle()))
                .map(ParsedHeader::chunkId)
                .toList();
    }

    private EvalDataset loadDataset() throws IOException {
        try (InputStream in = new ClassPathResource("eval/answer-eval-dataset.json").getInputStream()) {
            return objectMapper.readValue(in, EvalDataset.class);
        }
    }

    private static float[] embedText(String text) {
        float[] vec = new float[DIMENSIONS];
        String lower = text.toLowerCase(Locale.ROOT);

        if (lower.contains("canary and cutover")) {
            vec[5] = 0.70710678f;
            vec[6] = 0.70710678f;
            return vec;
        }
        if (lower.contains("internal auth and the orders api")) {
            vec[2] = 0.70710678f;
            vec[4] = 0.70710678f;
            return vec;
        }
        if (lower.contains("production failover and emergency db")) {
            vec[7] = 0.70710678f;
            vec[11] = 0.70710678f;
            return vec;
        }
        if (lower.contains("local setup and internal auth")) {
            vec[0] = 0.70710678f;
            vec[2] = 0.70710678f;
            return vec;
        }
        // Simulate irrelevant context retrieved alongside relevant Orders API chunk for ANS-10
        if (lower.contains("pagination defaults")) {
            vec[4] = 0.8f;
            vec[0] = 0.6f;
            return vec;
        }

        if (text.contains("TOPIC_LOCAL_ENV") || lower.contains("local environment")) {
            vec[0] = 1.0f;
        } else if (text.contains("TOPIC_CODING_STANDARDS") || lower.contains("coding standards")) {
            vec[1] = 1.0f;
        } else if (text.contains("TOPIC_INTERNAL_AUTH") || lower.contains("what is jwt")) {
            vec[2] = 1.0f;
        } else if (text.contains("TOPIC_VAULT_ROTATION") || lower.contains("vault root keys")) {
            vec[3] = 1.0f;
        } else if (text.contains("TOPIC_ORDERS_API")) {
            vec[4] = 1.0f;
        } else if (text.contains("PHASE_ONE_CANARY")) {
            vec[5] = 1.0f;
        } else if (text.contains("PHASE_TWO_CUTOVER")) {
            vec[6] = 1.0f;
        } else if (text.contains("TOPIC_PROD_FAILOVER")) {
            vec[7] = 1.0f;
        } else if (text.contains("TOPIC_KAFKA_LAG") || lower.contains("kafka consumer lag")) {
            vec[8] = 1.0f;
        } else if (text.contains("TOPIC_REDIS_ERRORS") || lower.contains("redis connection pool")) {
            vec[9] = 1.0f;
        } else if (text.contains("TOPIC_SERVICE_OWNERSHIP") || lower.contains("owns orders-service")) {
            vec[10] = 1.0f;
        } else if (text.contains("TOPIC_EMERGENCY_DB") || lower.contains("emergency db recovery")) {
            vec[11] = 1.0f;
        } else if (lower.contains("kubernetes ingress tls")) {
            vec[12] = 1.0f;
        } else {
            vec[13] = 1.0f;
        }
        return vec;
    }

    record ParsedHeader(String chunkId, String fileName, String sectionTitle) {}

    record EvalDataset(List<EvalDocument> documents, List<EvalCase> cases) {}

    record EvalDocument(String fileName, String defaultRole, String resourcePath) {}

    record EvalCase(
            String id,
            String category,
            String role,
            CitationPolicy citationPolicy,
            String question,
            List<String> requiredFacts,
            List<List<String>> requiredFactGroups,
            boolean expectAbstention,
            List<SourceRef> expectedSources,
            List<String> forbiddenTerms,
            boolean requiresContradictionAck
    ) {}
}
