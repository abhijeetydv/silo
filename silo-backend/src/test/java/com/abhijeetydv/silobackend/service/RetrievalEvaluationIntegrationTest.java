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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class RetrievalEvaluationIntegrationTest {

    private static final int DIMENSIONS = 768;
    private static final String EVAL_ADMIN_EMAIL = "eval-admin@silo.dev";

    @TestConfiguration
    static class EvalEmbeddingConfig {
        @Bean
        @Primary
        EmbeddingModel evalEmbeddingModel() {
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
        String dbName = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        assertEquals("silo_test_db", dbName, "Retrieval evaluation must run against silo_test_db");

        dataset = loadDataset();
        cleanupSeededData();

        userRepository.save(User.builder()
                .name("Eval Admin")
                .email(EVAL_ADMIN_EMAIL)
                .password("hash")
                .role(roleRepository.findByNameIgnoreCase("ADMIN").orElseThrow())
                .build());

        for (EvalDocument doc : dataset.documents()) {
            ClassPathResource resource = new ClassPathResource(doc.resourcePath());
            byte[] bytes = resource.getContentAsByteArray();
            MockMultipartFile multipartFile = new MockMultipartFile(
                    "file", doc.fileName(), "text/markdown", bytes);
            DocumentSummaryResponse summary = documentService.upload(multipartFile, doc.defaultRole(), EVAL_ADMIN_EMAIL);
            seededDocumentIds.add(summary.id());
        }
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
    }

    @Test
    void evaluatesRetrievalQualityAndRoleIsolationAcrossDataset() {
        List<CaseResult> results = new ArrayList<>();
        for (EvalCase evalCase : dataset.cases()) {
            List<Document> retrieved = chatService.retrieveAuthorizedChunks(evalCase.question(), evalCase.role());
            results.add(RetrievalEvaluationMetrics.evaluateCase(
                    evalCase.id(),
                    evalCase.category(),
                    evalCase.role(),
                    evalCase.expectEmpty(),
                    evalCase.expectedChunks(),
                    retrieved));
        }

        EvaluationSummary summary = RetrievalEvaluationMetrics.summarize(results);
        System.out.println(RetrievalEvaluationMetrics.formatReport(summary));

        assertEquals(0, summary.totalUnauthorizedCount(), "Zero unauthorized chunks may be retrieved");
        assertEquals(1.0, summary.abstentionAccuracy(), 1e-6,
                "Missing-info and role-restricted queries must abstain");
        assertEquals(summary.multiDocCases(), summary.multiDocPassed(),
                "Multi-document queries must retrieve all expected source chunks");
        assertTrue(summary.overallRecallAt5() > 0.0, "Positive retrieval recall must be measured");
    }

    private EvalDataset loadDataset() throws IOException {
        try (InputStream in = new ClassPathResource("eval/retrieval-eval-dataset.json").getInputStream()) {
            return objectMapper.readValue(in, EvalDataset.class);
        }
    }

    private static float[] embedText(String text) {
        float[] vec = new float[DIMENSIONS];
        String lower = text.toLowerCase();

        // Multi-document queries combine two topic dimensions equally (0.707 each)
        if (lower.contains("internal auth and the orders api")) {
            vec[2] = 0.70710678f;
            vec[4] = 0.70710678f;
            return vec;
        }
        if (lower.contains("production failover and emergency db recovery")) {
            vec[7] = 0.70710678f;
            vec[11] = 0.70710678f;
            return vec;
        }

        if (text.contains("TOPIC_LOCAL_ENV") || lower.contains("local environment")) {
            vec[0] = 1.0f;
        } else if (text.contains("TOPIC_CODING_STANDARDS") || lower.contains("coding standards")) {
            vec[1] = 1.0f;
        } else if (text.contains("TOPIC_INTERNAL_AUTH") || lower.contains("internal jwt auth")) {
            vec[2] = 1.0f;
        } else if (text.contains("TOPIC_VAULT_ROTATION") || lower.contains("vault root keys")) {
            vec[3] = 1.0f;
        } else if (text.contains("TOPIC_ORDERS_API") || lower.contains("orders api")) {
            vec[4] = 1.0f;
        } else if (text.contains("PHASE_ONE_CANARY") || lower.contains("canary steps")) {
            vec[5] = 1.0f;
        } else if (text.contains("PHASE_TWO_CUTOVER") || lower.contains("promote the canary cutover")) {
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
            vec[12] = 1.0f; // Orthogonal to all corpus documents (missing-info)
        } else {
            vec[13] = 1.0f;
        }
        return vec;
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
