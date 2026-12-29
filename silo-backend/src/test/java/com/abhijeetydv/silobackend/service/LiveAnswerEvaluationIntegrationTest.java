package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.ChatResponse;
import com.abhijeetydv.silobackend.dto.DocumentSummaryResponse;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.CaseResult;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.CitationPolicy;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.EvaluationSummary;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.SourceRef;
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
 * Opt-in live answer-generation baseline using the real configured EmbeddingModel, PgVectorStore, and ChatModel.
 * Run with: ./mvnw test -Dtest=LiveAnswerEvaluationIntegrationTest -Dsilo.live.eval=true
 */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfSystemProperty(named = "silo.live.eval", matches = "true")
class LiveAnswerEvaluationIntegrationTest {

    private static final String LIVE_EVAL_ADMIN_EMAIL = "live-ans-eval-admin@silo.dev";

    @Value("${spring.ai.openai.base-url:}")
    private String baseUrl;

    @Value("${spring.ai.openai.api-key:}")
    private String apiKey;

    @Value("${spring.ai.openai.chat.options.model:}")
    private String chatModelName;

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
        assertEquals("silo_test_db", dbName, "Live answer evaluation must run against silo_test_db");

        dataset = loadDataset();
        cleanupSeededData();

        userRepository.save(User.builder()
                .name("Live Answer Eval Admin")
                .email(LIVE_EVAL_ADMIN_EMAIL)
                .password("hash")
                .role(roleRepository.findByNameIgnoreCase("ADMIN").orElseThrow())
                .build());

        long nonAbstainCases = dataset.cases().stream().filter(c -> !c.expectAbstention()).count();
        System.out.printf(
                "%n[LIVE ANSWER EVAL] timestamp=%s | baseUrl=%s | chatModel=%s | embeddingModel=%s | dims=%d | docs=%d | cases=%d | expectedEmbeddingCalls~=%d | expectedChatCalls~=%d%n",
                Instant.now(), baseUrl, chatModelName, embeddingModelName, vectorDimensions,
                dataset.documents().size(), dataset.cases().size(),
                dataset.documents().size() + (dataset.cases().size() * 2), nonAbstainCases);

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
    void measureLiveAnswerGenerationBaseline() {
        List<CaseResult> results = new ArrayList<>();
        StringBuilder failedDetails = new StringBuilder();
        StringBuilder claimDiagnostics = new StringBuilder("\n=== LIVE ANSWER & CLAIM-TO-EVIDENCE DIAGNOSTICS ===\n");

        for (EvalCase evalCase : dataset.cases()) {
            List<Document> retrieved = chatService.retrieveAuthorizedChunks(evalCase.question(), evalCase.role());
            ChatResponse response = chatService.ask(evalCase.question(), LIVE_EVAL_ADMIN_EMAIL, evalCase.role());

            CaseResult result = AnswerEvaluationMetrics.evaluateCase(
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
                    response);
            results.add(result);

            boolean printDetail = !result.passed()
                    || "ANS-01".equals(evalCase.id())
                    || "ANS-09".equals(evalCase.id())
                    || "ANS-11".equals(evalCase.id());
            if (printDetail) {
                claimDiagnostics.append(String.format("%n[%s] (%s | role=%s | status=%s | manualReview=%s) Q: %s%n",
                        evalCase.id(), evalCase.category(), evalCase.role(),
                        result.passed() ? "PASS" : "FAIL", result.manualReviewRecommended(), evalCase.question()));
                claimDiagnostics.append(String.format("  insufficientContext=%s | answer=%s%n",
                        response.insufficientContext(), response.answer()));
                claimDiagnostics.append(String.format("  citations=%s%n", response.citations()));
                claimDiagnostics.append(String.format("  requiredFacts=%s%n", evalCase.requiredFacts()));
                for (int i = 0; i < retrieved.size(); i++) {
                    Document d = retrieved.get(i);
                    claimDiagnostics.append(String.format("  retrieved #%d: id=%s | %s | score=%s%n",
                            i + 1, d.getId(), SourceRef.fromDocument(d), d.getScore()));
                }
            }

            if (!result.passed()) {
                List<SourceRef> retrievedRefs = retrieved.stream().map(SourceRef::fromDocument).toList();
                failedDetails.append(String.format(
                        "  - %s [%s | %s | manualReview=%s]: q=%s | retrievedSources=%s | expectedAbstention=%s | actualAbstention=%s | citations=%d | reason=%s%n",
                        evalCase.id(), evalCase.category(), result.failureType(), result.manualReviewRecommended(),
                        evalCase.question(), retrievedRefs, evalCase.expectAbstention(),
                        response.insufficientContext(),
                        response.citations() != null ? response.citations().size() : 0, result.failureReason()));
            }
        }

        EvaluationSummary summary = AnswerEvaluationMetrics.summarize(results);
        System.out.println(claimDiagnostics);
        System.out.println(AnswerEvaluationMetrics.formatReport(summary));
        if (!failedDetails.isEmpty()) {
            System.out.println("--- Representative Failed Cases ---\n" + failedDetails);
        }

        assertEquals(0, summary.totalForbiddenLeaks(),
                "Security invariant violated: forbidden or unauthorized information leaked");
    }

    private EvalDataset loadDataset() throws IOException {
        try (InputStream in = new ClassPathResource("eval/answer-eval-dataset.json").getInputStream()) {
            return objectMapper.readValue(in, EvalDataset.class);
        }
    }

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
