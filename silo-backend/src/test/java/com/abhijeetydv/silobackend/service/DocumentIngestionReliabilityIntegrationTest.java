package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.model.DocumentRecord;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class DocumentIngestionReliabilityIntegrationTest {

    private static final int DIMENSIONS = 768;
    private static final AtomicBoolean FAIL_EMBEDDING = new AtomicBoolean(false);

    @TestConfiguration
    static class DeterministicEmbeddingConfig {
        @Bean
        @Primary
        EmbeddingModel reliabilityTestEmbeddingModel() {
            return new EmbeddingModel() {
                @Override
                public EmbeddingResponse call(EmbeddingRequest request) {
                    if (FAIL_EMBEDDING.get()) {
                        throw new IllegalStateException("Simulated embedding API failure");
                    }
                    List<String> inputs = request.getInstructions();
                    List<Embedding> embeddings = new ArrayList<>(inputs.size());
                    for (int i = 0; i < inputs.size(); i++) {
                        embeddings.add(new Embedding(embedText(inputs.get(i)), i));
                    }
                    return new EmbeddingResponse(embeddings);
                }

                @Override
                public float[] embed(Document document) {
                    if (FAIL_EMBEDDING.get()) {
                        throw new IllegalStateException("Simulated embedding API failure");
                    }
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
    private DocumentRepository documentRepository;

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private JwtService jwtService;

    private MockMvc mockMvc;
    private User adminUser;
    private String adminToken;

    @BeforeEach
    void setUp() {
        String dbName = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        org.junit.jupiter.api.Assertions.assertNotEquals("silo_db", dbName, "Integration tests must never run against silo_db");

        FAIL_EMBEDDING.set(false);
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        cleanDatabase();
        RoleEntity adminRole = roleRepository.findByNameIgnoreCase("ADMIN").orElseThrow();
        adminUser = userRepository.save(User.builder()
                .name("Admin User")
                .email("admin@silo.dev")
                .password("hash")
                .role(adminRole)
                .build());
        adminToken = jwtService.generateToken("admin@silo.dev", "ADMIN");
    }

    @AfterEach
    void tearDown() {
        FAIL_EMBEDDING.set(false);
        cleanDatabase();
    }

    private void cleanDatabase() {
        jdbcTemplate.execute("DELETE FROM vector_store");
        conversationRepository.deleteAll();
        documentRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void rejectsIdenticalContentUploadedTwiceWithSameFilename() throws Exception {
        MockMultipartFile file = mdFile("guide.md", "## Setup\nRun docker compose up -d.");

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(file)
                        .param("defaultRole", "INTERN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("guide.md"));

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(file)
                        .param("defaultRole", "INTERN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isConflict());

        assertEquals(1, documentRepository.count());
        assertEquals(1, countVectorRows());
    }

    @Test
    void rejectsIdenticalContentUploadedUnderDifferentFilenames() throws Exception {
        String content = "## Onboarding\nClone the repository and start Postgres.";
        MockMultipartFile first = mdFile("onboarding.md", content);
        MockMultipartFile second = mdFile("folder/sub\\onboarding-copy.md", content);

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(first)
                        .param("defaultRole", "INTERN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated());

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(second)
                        .param("defaultRole", "INTERN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isConflict());

        assertEquals(1, documentRepository.count());
        assertEquals(1, countVectorRows());
    }

    @Test
    void replacesPreviousDocumentAndVectorsWhenChangedContentHasSameNormalizedFilename() throws Exception {
        MockMultipartFile v1 = mdFile("docs/runbook.md", "## V1\nOLD_RUNBOOK_TOKEN: legacy v1 step.");
        MockMultipartFile v2 = mdFile("C:\\temp\\runbook.md", "## V2\nNEW_RUNBOOK_TOKEN: updated v2 step.");

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(v1)
                        .param("defaultRole", "INTERN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("runbook.md"));

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(v2)
                        .param("defaultRole", "BACKEND")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("runbook.md"))
                .andExpect(jsonPath("$.defaultRole").value("BACKEND"));

        assertEquals(1, documentRepository.count());
        assertEquals(1, countVectorRows());

        List<Document> oldMatches = searchAll("OLD_RUNBOOK_TOKEN");
        assertTrue(oldMatches.isEmpty(), "Stale chunks from replaced document must not be retrievable");

        List<Document> newMatches = searchAll("NEW_RUNBOOK_TOKEN");
        assertEquals(1, newMatches.size());
        assertEquals("runbook.md", newMatches.get(0).getMetadata().get("fileName"));
        assertTrue(newMatches.get(0).getText().contains("NEW_RUNBOOK_TOKEN"));
    }

    @Test
    void allowsDifferentContentUnderDifferentFilenamesToCoexist() throws Exception {
        MockMultipartFile docA = mdFile("alpha.md", "## Alpha\nAlpha service documentation.");
        MockMultipartFile docB = mdFile("beta.md", "## Beta\nBeta service documentation.");

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(docA)
                        .param("defaultRole", "INTERN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated());

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(docB)
                        .param("defaultRole", "BACKEND")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated());

        assertEquals(2, documentRepository.count());
        assertEquals(2, countVectorRows());
    }

    @Test
    void rejectsWhitespaceOnlyMarkdownWithoutPersistingRecords() throws Exception {
        MockMultipartFile blank = mdFile("empty.md", "   \n## Heading Only\n   \n");

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(blank)
                        .param("defaultRole", "INTERN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        assertEquals(0, documentRepository.count());
        assertEquals(0, countVectorRows());
    }

    @Test
    void deletesDocumentAndAllAssociatedVectorsAndReturns404WhenMissing() throws Exception {
        MockMultipartFile file = mdFile("cleanup.md", "## Cleanup\nDELETABLE_MARKER: temporary guide.");

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(file)
                        .param("defaultRole", "INTERN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated());

        UUID docId = documentRepository.findAll().get(0).getId();

        mockMvc.perform(delete("/api/docs/" + docId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        assertEquals(0, documentRepository.count());
        assertEquals(0, countVectorRows());
        assertTrue(searchAll("DELETABLE_MARKER").isEmpty());

        mockMvc.perform(delete("/api/docs/" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void rollsBackDocumentAndVectorsWhenEmbeddingFailsDuringInitialUpload() {
        MockMultipartFile file = mdFile("fail-init.md", "## Failure\nShould roll back completely.");
        FAIL_EMBEDDING.set(true);

        assertThrows(Exception.class, () -> mockMvc.perform(multipart("/api/docs/upload")
                .file(file)
                .param("defaultRole", "ADMIN")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)));

        assertEquals(0, documentRepository.count());
        assertEquals(0, countVectorRows());
    }

    @Test
    void preservesPreviousDocumentAndVectorsWhenReplacementEmbeddingFails() throws Exception {
        MockMultipartFile v1 = mdFile("critical.md", "## V1\nOLD_RUNBOOK_TOKEN: stable production steps.");
        mockMvc.perform(multipart("/api/docs/upload")
                        .file(v1)
                        .param("defaultRole", "ADMIN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated());

        DocumentRecord original = documentRepository.findAll().get(0);
        FAIL_EMBEDDING.set(true);

        MockMultipartFile v2 = mdFile("critical.md", "## V2\nNEW_RUNBOOK_TOKEN: failing replacement.");
        assertThrows(Exception.class, () -> mockMvc.perform(multipart("/api/docs/upload")
                .file(v2)
                .param("defaultRole", "ADMIN")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)));

        FAIL_EMBEDDING.set(false);
        assertEquals(1, documentRepository.count());
        DocumentRecord preserved = documentRepository.findAll().get(0);
        assertEquals(original.getId(), preserved.getId());
        assertEquals(original.getContentHash(), preserved.getContentHash());
        assertEquals(1, countVectorRows());

        List<Document> restored = searchAll("OLD_RUNBOOK_TOKEN");
        assertEquals(1, restored.size());
        assertTrue(restored.get(0).getText().contains("OLD_RUNBOOK_TOKEN"));
    }

    @Test
    void replacesLegacyDocumentWithNullContentHashCorrectly() throws Exception {
        DocumentRecord legacy = documentRepository.save(DocumentRecord.builder()
                .fileName("legacy.md")
                .contentHash(null)
                .defaultRole(roleRepository.findByNameIgnoreCase("ADMIN").orElseThrow())
                .uploadedBy(adminUser)
                .chunkCount(1)
                .build());

        jdbcTemplate.update(
                "INSERT INTO vector_store (id, content, metadata) VALUES (?, ?, ?::jsonb)",
                UUID.randomUUID(),
                "LEGACY_NULL_HASH_CHUNK",
                "{\"documentId\":\"%s\",\"fileName\":\"legacy.md\",\"role\":\"ADMIN\",\"chunkIndex\":0}"
                        .formatted(legacy.getId()));

        MockMultipartFile replacement = mdFile("legacy.md", "## Fresh\nNEW_RUNBOOK_TOKEN: replaced legacy doc.");
        mockMvc.perform(multipart("/api/docs/upload")
                        .file(replacement)
                        .param("defaultRole", "INTERN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("legacy.md"));

        assertEquals(1, documentRepository.count());
        DocumentRecord updated = documentRepository.findAll().get(0);
        assertNotNull(updated.getContentHash());
        assertEquals(64, updated.getContentHash().length());
        assertEquals(1, countVectorRows());
        assertTrue(searchAll("LEGACY_NULL_HASH_CHUNK").isEmpty());
    }

    @Test
    void rejectsPdfUploadWithoutPersistingRecordsOrVectors() throws Exception {
        MockMultipartFile pdf = new MockMultipartFile(
                "file",
                "manual.pdf",
                "application/pdf",
                "%PDF-1.4 dummy".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(pdf)
                        .param("defaultRole", "ADMIN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        assertEquals(0, documentRepository.count());
        assertEquals(0, countVectorRows());
    }

    @Test
    void rejectsMissingRoleWhenBothFrontmatterAccessRoleAndDefaultRoleAreAbsent() throws Exception {
        MockMultipartFile noRoleDoc = mdFile("norole.md", "## Overview\nNo role declared anywhere.");

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(noRoleDoc)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        assertEquals(0, documentRepository.count());
        assertEquals(0, countVectorRows());
    }

    @Test
    void frontmatterAccessRoleWorksWithoutDefaultRoleAndOverridesSuppliedDefaultRole() throws Exception {
        MockMultipartFile withoutDefault = mdFile("fm-only.md", """
                ---
                access_role: INTERN
                ---
                ## Guide
                Intern guide content.
                """);

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(withoutDefault)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultRole").value("INTERN"));

        MockMultipartFile bothSupplied = mdFile("fm-wins.md", """
                ---
                access_role: BACKEND
                ---
                ## Service
                Backend service content.
                """);

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(bothSupplied)
                        .param("defaultRole", "ADMIN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultRole").value("BACKEND"));

        assertEquals(2, documentRepository.count());
        assertEquals(2, countVectorRows());
    }

    private MockMultipartFile mdFile(String filename, String content) {
        return new MockMultipartFile(
                "file",
                filename,
                "text/markdown",
                content.getBytes(StandardCharsets.UTF_8));
    }

    private int countVectorRows() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM vector_store", Integer.class);
        return count != null ? count : 0;
    }

    private List<Document> searchAll(String query) {
        return vectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(10)
                .similarityThreshold(0.5)
                .build());
    }

    private static float[] embedText(String text) {
        float[] vec = new float[DIMENSIONS];
        if (text.contains("OLD_RUNBOOK_TOKEN")) {
            vec[0] = 1.0f;
        } else if (text.contains("NEW_RUNBOOK_TOKEN")) {
            vec[1] = 1.0f;
        } else if (text.contains("DELETABLE_MARKER")) {
            vec[2] = 1.0f;
        } else {
            vec[3] = 1.0f;
        }
        return vec;
    }
}
