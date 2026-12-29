package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.DocumentSummaryResponse;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.service.RetrievalEvaluationMetrics.CaseResult;
import com.abhijeetydv.silobackend.service.RetrievalEvaluationMetrics.ChunkKey;
import com.abhijeetydv.silobackend.service.RetrievalEvaluationMetrics.EvaluationSummary;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Opt-in live retrieval baseline using the real configured EmbeddingModel and PgVectorStore.
 * Run with: ./mvnw test -Dtest=LiveRetrievalEvaluationIntegrationTest -Dsilo.live.eval=true
 */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfSystemProperty(named = "silo.live.eval", matches = "true")
class LiveRetrievalEvaluationIntegrationTest {

    private static final String LIVE_EVAL_ADMIN_EMAIL = "live-ret-eval-admin@silo.dev";

    @Value("${spring.ai.openai.base-url:}")
    private String baseUrl;

    @Value("${spring.ai.openai.api-key:}")
    private String apiKey;

    @Value("${spring.ai.openai.embedding.options.model:}")
    private String embeddingModelName;

    @Value("${spring.ai.vectorstore.pgvector.dimensions:0}")
    private int vectorDimensions;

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
    private ObjectMapper objectMapper;

    private final List<UUID> seededDocumentIds = new ArrayList<>();
    private EvalDataset dataset;

    @BeforeEach
    void setUp() throws IOException {
        if (apiKey == null || apiKey.isBlank() || apiKey.startsWith("your-")) {
            throw new IllegalStateException(
                    "Live evaluation enabled but spring.ai.openai.api-key (GEMINI_API_KEY) is missing or placeholder.");
        }
        String dbName = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        assertEquals("silo_test_db", dbName, "Live retrieval evaluation must run against silo_test_db");

        dataset = loadDataset();
        cleanupSeededData();

        userRepository.save(User.builder()
                .name("Live Retrieval Eval Admin")
                .email(LIVE_EVAL_ADMIN_EMAIL)
                .password("hash")
                .role(roleRepository.findByNameIgnoreCase("ADMIN").orElseThrow())
                .build());

        System.out.printf(
                "%n[LIVE RETRIEVAL EVAL] timestamp=%s | baseUrl=%s | embeddingModel=%s | dims=%d | docs=%d | cases=%d | expectedEmbeddingCalls~=%d | expectedChatCalls=0%n",
                Instant.now(), baseUrl, embeddingModelName, vectorDimensions,
                dataset.documents().size(), dataset.cases().size(),
                dataset.documents().size() + dataset.cases().size());

        for (EvalDocument doc : dataset.documents()) {
            byte[] bytes = new ClassPathResource(doc.resourcePath()).getContentAsByteArray();
            MockMultipartFile multipartFile = new MockMultipartFile(
                    "file", doc.fileName(), "text/markdown", bytes);
            DocumentSummaryResponse summary = documentService.upload(
                    multipartFile, doc.defaultRole(), LIVE_EVAL_ADMIN_EMAIL);
            seededDocumentIds.add(summary.id());
        }
    }

    @AfterEach
    void tearDown() {
        cleanupSeededData();
    }

    private void cleanupSeededData() {
        if (dataset != null) {
            for (EvalDocument doc : dataset.documents()) {
                documentRepository.findByFileName(doc.fileName())
                        .ifPresent(existing -> documentService.deleteDocument(existing.getId()));
            }
        }
        for (UUID id : seededDocumentIds) {
            if (documentRepository.existsById(id)) {
                documentService.deleteDocument(id);
            }
        }
        seededDocumentIds.clear();
        userRepository.findByEmail(LIVE_EVAL_ADMIN_EMAIL).ifPresent(userRepository::delete);
    }

    @Test
    void measureLiveRetrievalBaseline() {
        List<CaseResult> results = new ArrayList<>();
        StringBuilder diagnostics = new StringBuilder("\n=== LIVE RETRIEVAL DIAGNOSTICS (PER-QUERY) ===\n");

        for (EvalCase evalCase : dataset.cases()) {
            List<Document> retrieved = chatService.retrieveAuthorizedChunks(evalCase.question(), evalCase.role());
            CaseResult caseResult = RetrievalEvaluationMetrics.evaluateCase(
                    evalCase.id(),
                    evalCase.category(),
                    evalCase.role(),
                    evalCase.expectEmpty(),
                    evalCase.expectedChunks(),
                    retrieved);
            results.add(caseResult);

            diagnostics.append(String.format("%n[%s] (%s | role=%s | expectEmpty=%s) Q: %s%n",
                    evalCase.id(), evalCase.category(), evalCase.role(), evalCase.expectEmpty(), evalCase.question()));
            diagnostics.append(String.format("  Expected: %s%n", evalCase.expectedChunks()));
            if (retrieved.isEmpty()) {
                diagnostics.append("  Retrieved: <EMPTY>\n");
            } else {
                for (int i = 0; i < retrieved.size(); i++) {
                    Document doc = retrieved.get(i);
                    ChunkKey key = ChunkKey.fromDocument(doc);
                    Object role = doc.getMetadata().get("role");
                    Object distance = doc.getMetadata().get("distance");
                    Double score = doc.getScore();
                    boolean relevant = evalCase.expectedChunks().contains(key);
                    diagnostics.append(String.format("  #%d [%s] %s | role=%s | score=%s | distance=%s%n",
                            i + 1, relevant ? "RELEVANT" : "IRRELEVANT", key, role, score, distance));
                }
            }
        }

        EvaluationSummary summary = RetrievalEvaluationMetrics.summarize(results);
        System.out.println(diagnostics);
        System.out.println(RetrievalEvaluationMetrics.formatReport(summary));

        assertEquals(0, summary.totalUnauthorizedCount(),
                "String isolation invariant violated: unauthorized chunks were retrieved");
    }

    private EvalDataset loadDataset() throws IOException {
        try (InputStream in = new ClassPathResource("eval/retrieval-eval-dataset.json").getInputStream()) {
            return objectMapper.readValue(in, EvalDataset.class);
        }
    }

    record EvalDataset(List<EvalDocument> documents, List<EvalCase> cases) {}

    record EvalDocument(String fileName, String defaultRole, String resourcePath) {}

    record EvalCase(
            String id,
            String category,
            String role,
            String question,
            boolean expectEmpty,
            List<ChunkKey> expectedChunks,
            List<String> restrictedRoles
    ) {}
}
