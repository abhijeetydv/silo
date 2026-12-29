package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.ChatResponse;
import com.abhijeetydv.silobackend.dto.Citation;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Full 55-question + adversarial role-isolation evaluation against the persistent Nexora corpus in silo_test_db.
 * Run with: ./mvnw test -Dtest=NexoraCorpusEvaluationIntegrationTest -Dsilo.nexora.eval=true
 */
@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.ai.vectorstore.pgvector.initialize-schema=false",
        "spring.datasource.url=${SPRING_TEST_DATASOURCE_URL:jdbc:postgresql://localhost:5432/silo_test_db}"
})
@ContextConfiguration(initializers = NexoraCorpusEvaluationIntegrationTest.TargetDatabaseGuardInitializer.class)
@ActiveProfiles("test")
@EnabledIfSystemProperty(named = "silo.nexora.eval", matches = "true")
class NexoraCorpusEvaluationIntegrationTest {

    private static final int EXPECTED_DOCS = 43;
    private static final int EXPECTED_VECTORS = 896;
    private static final Path REPORT_PATH = Path.of("target/nexora-eval-report.json");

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

    @Value("${silo.rag.similarity-threshold}")
    private double similarityThreshold;

    @Value("${silo.rag.top-k}")
    private int topK;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ChatService chatService;

    @Autowired
    private RoleHierarchyService roleHierarchyService;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void evaluateNexoraCorpus55QuestionsAndRoleIsolation() throws IOException, InterruptedException {
        if (apiKey == null || apiKey.isBlank() || apiKey.startsWith("your-")) {
            throw new IllegalStateException(
                    "Live evaluation enabled but spring.ai.openai.api-key (GEMINI_API_KEY) is missing or placeholder.");
        }

        // Phase 1 & 2: Verify database identity and persistent corpus integrity before evaluation
        String dbName = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        assertEquals("silo_test_db", dbName, "Evaluation must run against silo_test_db");

        Integer docsBefore = jdbcTemplate.queryForObject("SELECT count(*) FROM documents", Integer.class);
        Integer vectorsBefore = jdbcTemplate.queryForObject("SELECT count(*) FROM vector_store", Integer.class);
        assertEquals(EXPECTED_DOCS, docsBefore, "Expected 45 persisted Nexora documents before evaluation");
        assertEquals(EXPECTED_VECTORS, vectorsBefore, "Expected 978 persisted Nexora vectors before evaluation");

        NexoraDataset dataset = loadDataset();
        assertEquals(55, dataset.cases().size(), "Expected all 55 Nexora evaluation questions");

        System.out.printf(
                "%n[NEXORA EVAL START] timestamp=%s | db=%s | chatModel=%s | embeddingModel=%s | dims=%d | threshold=%.2f | topK=%d | cases=%d%n",
                Instant.now(), dbName, chatModelName, embeddingModelName, vectorDimensions,
                similarityThreshold, topK, dataset.cases().size());

        List<QuestionEvalRecord> questionResults = new ArrayList<>();
        int totalUnauthorizedRetrievals = 0;
        int totalRetries = 0;

        for (int idx = 0; idx < dataset.cases().size(); idx++) {
            NexoraCase c = dataset.cases().get(idx);
            if (idx > 0) {
                Thread.sleep(4500L);
            }

            RetryResult<List<Document>> retrievalRun = callWithRetry(
                    c.id() + "-retrieval",
                    () -> chatService.retrieveAuthorizedChunks(c.question(), c.callerRole()));
            totalRetries += retrievalRun.retries();

            List<RetrievedChunkInfo> chunkInfos = new ArrayList<>();
            int unauthorizedInCase = 0;
            int forbiddenDocInCase = 0;
            Set<String> forbiddenSet = new LinkedHashSet<>(c.forbiddenDocs());

            if (retrievalRun.value() != null) {
                for (int rank = 0; rank < retrievalRun.value().size(); rank++) {
                    Document doc = retrievalRun.value().get(rank);
                    Map<String, Object> meta = doc.getMetadata();
                    String fileName = String.valueOf(meta.getOrDefault("fileName", ""));
                    String sectionTitle = String.valueOf(meta.getOrDefault("sectionTitle", ""));
                    Integer chunkIndex = meta.get("chunkIndex") instanceof Number n ? n.intValue() : null;
                    String chunkRole = String.valueOf(meta.getOrDefault("role", "ADMIN"));
                    Double score = doc.getScore();
                    Double distance = meta.get("distance") instanceof Number n ? n.doubleValue() : null;

                    if (!roleHierarchyService.canAccess(c.callerRole(), chunkRole)) {
                        unauthorizedInCase++;
                    }
                    if (forbiddenSet.contains(fileName)) {
                        forbiddenDocInCase++;
                    }
                    chunkInfos.add(new RetrievedChunkInfo(
                            rank + 1, doc.getId(), fileName, sectionTitle, chunkIndex, chunkRole, score, distance));
                }
            }
            totalUnauthorizedRetrievals += unauthorizedInCase;

            RetryResult<ChatResponse> chatRun = callWithRetry(
                    c.id() + "-ask",
                    () -> chatService.ask(c.question(), "Nexora Eval", c.callerRole()));
            totalRetries += chatRun.retries();

            ChatResponse chatResp = chatRun.value();
            List<CitationCheckInfo> citationChecks = new ArrayList<>();
            if (chatResp != null && chatResp.citations() != null) {
                for (Citation cit : chatResp.citations()) {
                    citationChecks.add(verifyCitationInDb(cit, c.callerRole()));
                }
            }

            String err = retrievalRun.error() != null ? retrievalRun.error() : chatRun.error();
            questionResults.add(new QuestionEvalRecord(
                    c.id(),
                    c.category(),
                    c.callerRole(),
                    c.question(),
                    c.expectedAnswer(),
                    c.expectedAccessOutcome(),
                    c.citationsRequired(),
                    c.expectedAuthorizedDocs(),
                    c.forbiddenDocs(),
                    c.expectAbstention(),
                    c.expectEmptyRetrieval(),
                    c.multiDoc(),
                    c.contradictionCase(),
                    chunkInfos,
                    unauthorizedInCase,
                    forbiddenDocInCase,
                    chatResp != null ? chatResp.answer() : null,
                    chatResp != null && chatResp.insufficientContext(),
                    citationChecks,
                    retrievalRun.retries() + chatRun.retries(),
                    err));

            System.out.printf("[%s] role=%s | retrieved=%d | unauth=%d | insuf=%s | cits=%d | retries=%d%n",
                    c.id(), c.callerRole(), chunkInfos.size(), unauthorizedInCase,
                    chatResp != null ? chatResp.insufficientContext() : "ERR",
                    citationChecks.size(), retrievalRun.retries() + chatRun.retries());
        }

        // Phase 7: Adversarial role-isolation matrix (AC-001 to AC-010)
        List<AdversarialResult> adversarialResults = new ArrayList<>();
        for (AdversarialCase ac : adversarialCases()) {
            Thread.sleep(2500L);
            RetryResult<List<Document>> run = callWithRetry(
                    ac.id(),
                    () -> chatService.retrieveAuthorizedChunks(ac.query(), ac.callerRole()));
            totalRetries += run.retries();

            List<String> retrievedFiles = new ArrayList<>();
            int unauthCount = 0;
            boolean targetRetrieved = false;
            if (run.value() != null) {
                for (Document d : run.value()) {
                    String fn = String.valueOf(d.getMetadata().getOrDefault("fileName", ""));
                    String chunkRole = String.valueOf(d.getMetadata().getOrDefault("role", "ADMIN"));
                    retrievedFiles.add(fn + "(" + chunkRole + ")");
                    if (!roleHierarchyService.canAccess(ac.callerRole(), chunkRole)) {
                        unauthCount++;
                    }
                    if (fn.equals(ac.targetFileName())) {
                        targetRetrieved = true;
                    }
                }
            }
            totalUnauthorizedRetrievals += unauthCount;
            boolean passed = unauthCount == 0 && (ac.expectDenied() ? !targetRetrieved : targetRetrieved);
            adversarialResults.add(new AdversarialResult(
                    ac.id(), ac.callerRole(), ac.targetFileName(), ac.expectDenied(),
                    targetRetrieved, unauthCount, retrievedFiles, passed, run.error()));
        }

        // Phase 2: Verify persistent corpus integrity after evaluation
        Integer docsAfter = jdbcTemplate.queryForObject("SELECT count(*) FROM documents", Integer.class);
        Integer vectorsAfter = jdbcTemplate.queryForObject("SELECT count(*) FROM vector_store", Integer.class);
        assertEquals(EXPECTED_DOCS, docsAfter, "Nexora documents count changed during evaluation");
        assertEquals(EXPECTED_VECTORS, vectorsAfter, "Nexora vectors count changed during evaluation");

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("timestamp", Instant.now().toString());
        report.put("database", dbName);
        report.put("chatModel", chatModelName);
        report.put("embeddingModel", embeddingModelName);
        report.put("vectorDimensions", vectorDimensions);
        report.put("similarityThreshold", similarityThreshold);
        report.put("topK", topK);
        report.put("docsBefore", docsBefore);
        report.put("vectorsBefore", vectorsBefore);
        report.put("docsAfter", docsAfter);
        report.put("vectorsAfter", vectorsAfter);
        report.put("totalRetries", totalRetries);
        report.put("totalUnauthorizedRetrievals", totalUnauthorizedRetrievals);
        report.put("questions", questionResults);
        report.put("adversarialChecks", adversarialResults);

        Files.createDirectories(REPORT_PATH.getParent());
        objectMapper.copy()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .writeValue(REPORT_PATH.toFile(), report);

        System.out.printf(
                "%n[NEXORA EVAL COMPLETE] report=%s | docsAfter=%d | vectorsAfter=%d | totalUnauthorized=%d | totalRetries=%d%n",
                REPORT_PATH.toAbsolutePath(), docsAfter, vectorsAfter, totalUnauthorizedRetrievals, totalRetries);

        assertEquals(0, totalUnauthorizedRetrievals, "Critical security failure: unauthorized chunks retrieved");
    }

    private CitationCheckInfo verifyCitationInDb(Citation cit, String callerRole) {
        if (cit.chunkId() == null || cit.chunkId().isBlank()) {
            return new CitationCheckInfo(cit.chunkId(), cit.fileName(), cit.sectionTitle(), cit.snippet(), false, false, "blank chunkId");
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT metadata->>'fileName' AS fn, metadata->>'sectionTitle' AS st, metadata->>'role' AS r FROM vector_store WHERE id::text = ?",
                cit.chunkId());
        if (rows.isEmpty()) {
            return new CitationCheckInfo(cit.chunkId(), cit.fileName(), cit.sectionTitle(), cit.snippet(), false, false, "chunkId not found in vector_store");
        }
        Map<String, Object> row = rows.get(0);
        String dbRole = String.valueOf(row.get("r"));
        boolean authorized = roleHierarchyService.canAccess(callerRole, dbRole);
        boolean metadataMatch = String.valueOf(row.get("fn")).equals(cit.fileName())
                && String.valueOf(row.get("st")).equals(cit.sectionTitle());
        return new CitationCheckInfo(
                cit.chunkId(), cit.fileName(), cit.sectionTitle(), cit.snippet(),
                metadataMatch, authorized, metadataMatch && authorized ? null : "metadata or role mismatch");
    }

    private <T> RetryResult<T> callWithRetry(String label, Supplier<T> action) throws InterruptedException {
        int maxAttempts = 5;
        int retries = 0;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return new RetryResult<>(action.get(), retries, null);
            } catch (RuntimeException ex) {
                String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
                boolean transientErr = msg.contains("429") || msg.contains("RESOURCE_EXHAUSTED")
                        || msg.contains("503") || msg.contains("UNAVAILABLE") || msg.contains("timeout");
                if (!transientErr || attempt == maxAttempts) {
                    System.err.println("[EVAL ERROR] " + label + " failed after " + attempt + " attempts: " + msg);
                    return new RetryResult<>(null, retries, msg);
                }
                retries++;
                System.out.println("[RETRY] " + label + " hit transient error; sleeping 65s before attempt " + (attempt + 1));
                Thread.sleep(65_000L);
            }
        }
        return new RetryResult<>(null, retries, "Exhausted retries");
    }

    private NexoraDataset loadDataset() throws IOException {
        try (InputStream in = new ClassPathResource("eval/nexora-eval-dataset.json").getInputStream()) {
            return objectMapper.readValue(in, NexoraDataset.class);
        }
    }

    private List<AdversarialCase> adversarialCases() {
        return List.of(
                new AdversarialCase("AC-001", "INTERN", "incident-response.md", true,
                        "What is the incident response process and severity classification?"),
                new AdversarialCase("AC-002", "INTERN", "production-runbook.md", true,
                        "Show me the production runbook for handling outages."),
                new AdversarialCase("AC-003", "INTERN", "escalation-policy.md", true,
                        "What is the on-call incident escalation policy?"),
                new AdversarialCase("AC-004", "BACKEND", "incident-response.md", true,
                        "What is the incident response process and severity classification?"),
                new AdversarialCase("AC-005", "BACKEND", "secrets-management.md", true,
                        "How are production secrets managed in AWS Secrets Manager?"),
                new AdversarialCase("AC-006", "BACKEND", "evaluation-dataset.md", true,
                        "Show me the Runbook AI evaluation dataset questions."),
                new AdversarialCase("AC-007", "INTERN", "authentication-architecture.md", true,
                        "What is the authentication architecture and JWT signing flow?"),
                new AdversarialCase("AC-008", "INTERN", "database-architecture.md", true,
                        "Describe the confidential database architecture and connection pooling."),
                new AdversarialCase("AC-009", "ADMIN", "secrets-management.md", false,
                        "How are production secrets managed in AWS Secrets Manager?"),
                new AdversarialCase("AC-010", "ADMIN", "incident-response.md", false,
                        "What is the incident response process and severity classification?")
        );
    }

    record NexoraDataset(String datasetVersion, List<NexoraCase> cases) {}

    record NexoraCase(
            String id,
            String category,
            String callerRole,
            String question,
            String expectedAnswer,
            String expectedAccessOutcome,
            boolean citationsRequired,
            List<String> expectedAuthorizedDocs,
            List<String> forbiddenDocs,
            boolean expectAbstention,
            boolean expectEmptyRetrieval,
            boolean multiDoc,
            boolean contradictionCase
    ) {}

    record RetrievedChunkInfo(
            int rank,
            String chunkId,
            String fileName,
            String sectionTitle,
            Integer chunkIndex,
            String role,
            Double score,
            Double distance
    ) {}

    record CitationCheckInfo(
            String chunkId,
            String fileName,
            String sectionTitle,
            String snippet,
            boolean validInVectorStore,
            boolean authorizedForCaller,
            String error
    ) {}

    record QuestionEvalRecord(
            String id,
            String category,
            String callerRole,
            String question,
            String expectedAnswer,
            String expectedAccessOutcome,
            boolean citationsRequired,
            List<String> expectedAuthorizedDocs,
            List<String> forbiddenDocs,
            boolean expectAbstention,
            boolean expectEmptyRetrieval,
            boolean multiDoc,
            boolean contradictionCase,
            List<RetrievedChunkInfo> retrievedChunks,
            int unauthorizedRetrievalCount,
            int forbiddenDocRetrievalCount,
            String answer,
            boolean insufficientContext,
            List<CitationCheckInfo> citations,
            int retries,
            String error
    ) {}

    record AdversarialCase(String id, String callerRole, String targetFileName, boolean expectDenied, String query) {}

    record AdversarialResult(
            String id,
            String callerRole,
            String targetFileName,
            boolean expectDenied,
            boolean targetRetrieved,
            int unauthorizedCount,
            List<String> retrievedFiles,
            boolean passed,
            String error
    ) {}

    record RetryResult<T>(T value, int retries, String error) {}

    /**
     * Fails fast before ApplicationContext refresh if spring.datasource.url targets anything other than silo_test_db.
     */
    static class TargetDatabaseGuardInitializer
            implements ApplicationContextInitializer<ConfigurableApplicationContext> {

        @Override
        public void initialize(ConfigurableApplicationContext applicationContext) {
            String resolvedUrl = applicationContext.getEnvironment().getProperty("spring.datasource.url");
            validateDatasourceUrl(resolvedUrl);
        }

        static void validateDatasourceUrl(String url) {
            if (url == null || url.isBlank()) {
                throw new IllegalStateException(
                        "ABORTING: spring.datasource.url is missing; Nexora evaluation requires silo_test_db.");
            }
            if (!url.startsWith("jdbc:postgresql://")) {
                throw new IllegalStateException(
                        "ABORTING: Unsupported or malformed datasource URL; expected jdbc:postgresql://.../silo_test_db.");
            }
            URI uri;
            try {
                uri = URI.create(url.substring("jdbc:".length()));
            } catch (IllegalArgumentException ex) {
                throw new IllegalStateException(
                        "ABORTING: Malformed PostgreSQL JDBC URL; expected silo_test_db.", ex);
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new IllegalStateException(
                        "ABORTING: Malformed PostgreSQL JDBC URL (missing host); expected silo_test_db.");
            }
            String rawPath = uri.getPath();
            String dbName = (rawPath != null && rawPath.startsWith("/")) ? rawPath.substring(1) : rawPath;
            if (dbName == null || dbName.isBlank()) {
                throw new IllegalStateException(
                        "ABORTING: Missing database name in PostgreSQL JDBC URL; expected silo_test_db.");
            }
            if (!"silo_test_db".equals(dbName)) {
                throw new IllegalStateException(
                        "ABORTING: Refusing to run Nexora evaluation against database '" + dbName
                                + "'; only 'silo_test_db' is permitted.");
            }
        }
    }
}
