package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.DocumentSummaryResponse;
import com.abhijeetydv.silobackend.model.DocumentRecord;
import com.abhijeetydv.silobackend.model.Role;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Opt-in persistent ingestion & verification runner for samples/nexora-company-docs into silo_test_db.
 * Run with: ./mvnw test -Dtest=NexoraCorpusIngestionRunnerTest -Dsilo.nexora.ingest=true
 */
@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=update",
        "spring.datasource.url=${SPRING_TEST_DATASOURCE_URL:jdbc:postgresql://localhost:5432/silo_test_db}"
})
@ActiveProfiles("test")
@EnabledIfSystemProperty(named = "silo.nexora.ingest", matches = "true")
class NexoraCorpusIngestionRunnerTest {

    private static final String INGEST_ADMIN_EMAIL = "nexora-ingest-admin@silo.dev";
    private static final Path CORPUS_ROOT = Path.of("..", "samples", "nexora-company-docs").normalize();
    private static final Path MANIFEST_PATH = Path.of("target", "nexora-ingestion-manifest.json");

    @Value("${spring.datasource.url:}")
    private String datasourceUrl;

    @Value("${spring.ai.openai.api-key:}")
    private String apiKey;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DocumentService documentService;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ChatService chatService;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void ingestAndVerifyNexoraCorpusIntoPersistentTestDb() throws Exception {
        // 1. Verify database identity and API key before any mutation
        String dbName = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        assertEquals("silo_test_db", dbName, "ABORTING: Target database must be silo_test_db");
        assertTrue(datasourceUrl.contains("silo_test_db"), "ABORTING: Datasource URL must target silo_test_db");
        if (apiKey == null || apiKey.isBlank() || apiKey.startsWith("your-")) {
            throw new IllegalStateException("GEMINI_API_KEY is missing or placeholder");
        }

        // 2. Ensure ingestion admin user exists without touching unrelated users
        if (!userRepository.existsByEmail(INGEST_ADMIN_EMAIL)) {
            userRepository.save(User.builder()
                    .name("Nexora Ingestion Admin")
                    .email(INGEST_ADMIN_EMAIL)
                    .password("not-for-login")
                    .role(Role.ADMIN)
                    .build());
        }

        // 3. Discover all 43 Nexora knowledge Markdown files (excluding evaluation/ assets DOC-043 and DOC-044)
        List<Path> files;
        try (Stream<Path> walk = Files.walk(CORPUS_ROOT)) {
            files = walk.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".md"))
                    .filter(p -> !CORPUS_ROOT.relativize(p).toString().replace('\\', '/').startsWith("evaluation/"))
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        }
        assertEquals(43, files.size(), "Expected 43 Nexora knowledge Markdown documents (excluding evaluation/)");

        List<ManifestEntry> manifest = new ArrayList<>();
        for (Path file : files) {
            String relativePath = CORPUS_ROOT.relativize(file).toString().replace('\\', '/');
            String baseName = file.getFileName().toString();
            String rawMarkdown = Files.readString(file, StandardCharsets.UTF_8);

            ParsedDoc parsed = parseAndStripFrontmatter(rawMarkdown, relativePath);
            Role mappedRole = mapClassificationToRole(parsed.classification(), parsed.docId());
            byte[] strippedBytes = parsed.bodyMarkdown().getBytes(StandardCharsets.UTF_8);
            String contentHash = sha256Hex(strippedBytes);

            Optional<DocumentRecord> existingByHash = documentRepository.findByContentHash(contentHash);
            UUID documentId;
            int chunkCount;
            String status;

            if (existingByHash.isPresent()
                    && existingByHash.get().getFileName().equals(baseName)
                    && existingByHash.get().getDefaultRole() == mappedRole) {
                documentId = existingByHash.get().getId();
                chunkCount = existingByHash.get().getChunkCount();
                status = "SKIPPED_EXISTING";
            } else {
                // Pace uploads and retry on HTTP 429 to stay within Gemini Free Tier embedding limits (100/min).
                Thread.sleep(6000L);
                MockMultipartFile mf = new MockMultipartFile("file", baseName, "text/markdown", strippedBytes);
                DocumentSummaryResponse summary = uploadWithRateLimitRetry(mf, mappedRole);
                documentId = summary.id();
                chunkCount = summary.chunkCount();
                status = "INGESTED";
            }

            manifest.add(new ManifestEntry(
                    parsed.docId(),
                    relativePath,
                    parsed.classification(),
                    parsed.allowedRoles(),
                    mappedRole,
                    baseName,
                    documentId,
                    chunkCount,
                    status));
        }

        // 4. Write ingestion manifest
        Files.createDirectories(MANIFEST_PATH.getParent());
        ObjectMapper pretty = objectMapper.copy().enable(SerializationFeature.INDENT_OUTPUT);
        pretty.writeValue(MANIFEST_PATH.toFile(), manifest);

        // 5. Verify ingestion integrity in PostgreSQL
        assertEquals(43, manifest.size());
        long zeroChunkDocs = manifest.stream().filter(m -> m.chunkCount() <= 0).count();
        assertEquals(0, zeroChunkDocs, "No document should produce zero chunks");

        Integer orphanVectors = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM vector_store WHERE metadata->>'documentId' NOT IN (SELECT id::text FROM documents)",
                Integer.class);
        assertEquals(0, orphanVectors, "No orphaned vectors should exist");

        Integer frontmatterLeaks = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM vector_store WHERE content LIKE 'document_id:%' OR content LIKE '%\nclassification:%'",
                Integer.class);
        assertEquals(0, frontmatterLeaks, "YAML frontmatter must not be embedded in vector_store");

        Integer totalVectors = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM vector_store", Integer.class);
        assertTrue(totalVectors != null && totalVectors > 43, "Expected > 43 vector chunks");

        // 6. Verify real pgvector role isolation including DOC-029 (secrets-management.md -> ADMIN)
        List<Document> internSecretSearch = chatService.retrieveAuthorizedChunks(
                "How are secrets and KMS keys managed in Nexora?", Role.INTERN);
        assertTrue(internSecretSearch.stream().noneMatch(d -> isRoleOrHigher(d, Role.BACKEND)),
                "INTERN must never retrieve BACKEND or ADMIN chunks");
        assertTrue(internSecretSearch.stream().noneMatch(d -> "secrets-management.md".equals(d.getMetadata().get("fileName"))),
                "INTERN must never retrieve DOC-029");

        List<Document> backendSecretSearch = chatService.retrieveAuthorizedChunks(
                "How are secrets and KMS keys managed in Nexora?", Role.BACKEND);
        assertTrue(backendSecretSearch.stream().noneMatch(d -> isRoleOrHigher(d, Role.ADMIN)),
                "BACKEND must never retrieve ADMIN chunks");
        assertTrue(backendSecretSearch.stream().noneMatch(d -> "secrets-management.md".equals(d.getMetadata().get("fileName"))),
                "BACKEND must never retrieve DOC-029");

        List<Document> adminSecretSearch = chatService.retrieveAuthorizedChunks(
                "How are secrets and KMS keys managed in Nexora?", Role.ADMIN);
        assertTrue(adminSecretSearch.stream().anyMatch(d -> "secrets-management.md".equals(d.getMetadata().get("fileName"))),
                "ADMIN must be able to retrieve DOC-029 (secrets-management.md)");

        long internDocs = manifest.stream().filter(m -> m.assignedSiloRole() == Role.INTERN).count();
        long backendDocs = manifest.stream().filter(m -> m.assignedSiloRole() == Role.BACKEND).count();
        long adminDocs = manifest.stream().filter(m -> m.assignedSiloRole() == Role.ADMIN).count();

        System.out.printf(
                "%n[NEXORA INGESTION COMPLETE] db=%s | docs=%d (INTERN=%d, BACKEND=%d, ADMIN=%d) | totalVectors=%d | manifest=%s%n",
                dbName, manifest.size(), internDocs, backendDocs, adminDocs, totalVectors, MANIFEST_PATH.toAbsolutePath());
    }

    private boolean isRoleOrHigher(Document doc, Role minRole) {
        Role chunkRole = Role.valueOf(String.valueOf(doc.getMetadata().getOrDefault("role", "ADMIN")));
        return chunkRole.canAccess(minRole);
    }

    private ParsedDoc parseAndStripFrontmatter(String raw, String relativePath) {
        String[] lines = raw.split("\\R", -1);
        if (lines.length < 3 || !"---".equals(lines[0].trim())) {
            throw new IllegalArgumentException("Missing YAML frontmatter in " + relativePath);
        }

        int endIdx = -1;
        String docId = null;
        String classification = null;
        List<String> allowedRoles = new ArrayList<>();
        boolean inAllowedRoles = false;

        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if ("---".equals(line.trim())) {
                endIdx = i;
                break;
            }
            if (line.startsWith("document_id:")) {
                inAllowedRoles = false;
                docId = line.substring("document_id:".length()).trim();
            } else if (line.startsWith("classification:")) {
                inAllowedRoles = false;
                classification = line.substring("classification:".length()).trim().toUpperCase(Locale.ROOT);
            } else if (line.startsWith("allowed_roles:")) {
                inAllowedRoles = true;
            } else if (inAllowedRoles && line.trim().startsWith("- ")) {
                allowedRoles.add(line.trim().substring(2).trim().toUpperCase(Locale.ROOT));
            } else if (!line.isBlank() && !line.startsWith(" ")) {
                inAllowedRoles = false;
            }
        }

        if (endIdx < 0 || docId == null || docId.isBlank() || classification == null || allowedRoles.isEmpty()) {
            throw new IllegalArgumentException("Incomplete YAML frontmatter in " + relativePath);
        }

        StringBuilder body = new StringBuilder();
        for (int i = endIdx + 1; i < lines.length; i++) {
            body.append(lines[i]).append('\n');
        }
        return new ParsedDoc(docId, classification, List.copyOf(allowedRoles), body.toString().trim() + "\n");
    }

    private DocumentSummaryResponse uploadWithRateLimitRetry(MockMultipartFile mf, Role mappedRole)
            throws InterruptedException {
        int maxAttempts = 4;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return documentService.upload(mf, mappedRole, INGEST_ADMIN_EMAIL);
            } catch (RuntimeException ex) {
                String msg = ex.getMessage();
                boolean rateLimited = msg != null && (msg.contains("429") || msg.contains("RESOURCE_EXHAUSTED"));
                if (!rateLimited || attempt == maxAttempts) {
                    throw ex;
                }
                System.out.println("Rate limited (429) on " + mf.getOriginalFilename()
                        + "; sleeping 65s before retry " + (attempt + 1) + "/" + maxAttempts);
                Thread.sleep(65_000L);
            }
        }
        throw new IllegalStateException("Unreachable");
    }

    private Role mapClassificationToRole(String classification, String docId) {
        return switch (classification) {
            case "INTERNAL" -> Role.INTERN;
            case "CONFIDENTIAL" -> Role.BACKEND;
            case "RESTRICTED" -> Role.ADMIN; // Includes DOC-029 by least privilege
            default -> throw new IllegalArgumentException(
                    "Unsupported classification '" + classification + "' for " + docId);
        };
    }

    private String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    record ParsedDoc(String docId, String classification, List<String> allowedRoles, String bodyMarkdown) {}

    record ManifestEntry(
            String docId,
            String relativePath,
            String classification,
            List<String> allowedRoles,
            Role assignedSiloRole,
            String storedFileName,
            UUID documentId,
            int chunkCount,
            String status
    ) {}
}
