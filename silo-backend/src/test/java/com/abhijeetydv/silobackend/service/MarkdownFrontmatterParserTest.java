package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.DocumentSummaryResponse;
import com.abhijeetydv.silobackend.model.DocumentRecord;
import com.abhijeetydv.silobackend.model.Role;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MarkdownFrontmatterParserTest {

    private final MarkdownFrontmatterParser parser = new MarkdownFrontmatterParser();

    @Test
    void returnsEmptyWhenMarkdownHasNoLeadingFrontmatter() {
        String md = """
                # Engineering Runbook
                Standard markdown without YAML frontmatter.
                """;
        assertTrue(parser.parse(md).isEmpty());
    }

    @Test
    void parsesInternalConfidentialAndRestrictedClassifications() {
        String internal = """
                ---
                document_id: DOC-001
                title: Onboarding Guide
                classification: INTERNAL
                allowed_roles:
                  - INTERN
                  - BACKEND
                  - ADMIN
                tenant_id: nexora
                ---
                # Onboarding Guide
                Welcome to Nexora.
                """;

        MarkdownFrontmatterParser.ParsedFrontmatter parsedInternal = parser.parse(internal).orElseThrow();
        assertEquals(Role.INTERN, parsedInternal.effectiveRole());
        assertEquals("DOC-001", parsedInternal.externalDocumentId());
        assertEquals("Onboarding Guide", parsedInternal.title());
        assertEquals("INTERNAL", parsedInternal.classification());
        assertEquals("nexora", parsedInternal.tenantId());
        assertEquals(List.of("INTERN", "BACKEND", "ADMIN"), parsedInternal.allowedRoles());
        assertTrue(parsedInternal.bodyMarkdown().startsWith("# Onboarding Guide"));
        assertFalse(parsedInternal.bodyMarkdown().contains("classification:"));

        String confidential = """
                ---
                classification: CONFIDENTIAL
                ---
                # Order API
                """;
        assertEquals(Role.BACKEND, parser.parse(confidential).orElseThrow().effectiveRole());

        String restricted = """
                ---
                classification: RESTRICTED
                ---
                # Production Keys
                """;
        assertEquals(Role.ADMIN, parser.parse(restricted).orElseThrow().effectiveRole());
    }

    @Test
    void appliesLeastPrivilegeBetweenClassificationAndAllowedRoles() {
        // DOC-029 pattern: RESTRICTED + [BACKEND, ADMIN] -> ADMIN (never weakens classification)
        String doc029 = """
                ---
                document_id: DOC-029
                title: Secrets Management
                classification: RESTRICTED
                allowed_roles: [BACKEND, ADMIN]
                ---
                # Secrets Management
                """;
        assertEquals(Role.ADMIN, parser.parse(doc029).orElseThrow().effectiveRole());

        // Narrowing: INTERNAL + [BACKEND, ADMIN] -> BACKEND (allowed_roles narrows access)
        String narrowed = """
                ---
                classification: INTERNAL
                allowed_roles: [BACKEND, ADMIN]
                ---
                # Narrowed Internal Doc
                """;
        assertEquals(Role.BACKEND, parser.parse(narrowed).orElseThrow().effectiveRole());
    }

    @Test
    void stripsUtf8BomBeforeParsingFrontmatter() {
        String withBom = "\uFEFF---\nclassification: INTERNAL\n---\n# BOM Doc\n";
        MarkdownFrontmatterParser.ParsedFrontmatter parsed = parser.parse(withBom).orElseThrow();
        assertEquals(Role.INTERN, parsed.effectiveRole());
        assertEquals("# BOM Doc\n", parsed.bodyMarkdown());
    }

    @Test
    void rejectsUnclosedMalformedMissingOrUnsupportedFrontmatterWithBadRequest() {
        assertBadRequest("---\nclassification: INTERNAL\n# Missing closing delimiter");
        assertBadRequest("---\n---\n# Empty frontmatter");
        assertBadRequest("---\nclassification: [unclosed\n---\n# Broken YAML");
        assertBadRequest("---\ntitle: Missing Classification\n---\n# Body");
        assertBadRequest("---\nclassification: TOP_SECRET\n---\n# Body");
        assertBadRequest("---\nclassification: INTERNAL\nallowed_roles: []\n---\n# Body");
        assertBadRequest("---\nclassification: INTERNAL\nallowed_roles: [SUPERUSER]\n---\n# Body");
    }

    @Test
    @SuppressWarnings("unchecked")
    void documentServiceUploadStripsFrontmatterAppliesLeastPrivilegeAndPreservesInlineMarkers() {
        DocumentRepository documentRepository = mock(DocumentRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        VectorStore vectorStore = mock(VectorStore.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

        DocumentService documentService = new DocumentService(
                documentRepository,
                userRepository,
                new MarkdownRoleSplitter(),
                parser,
                vectorStore,
                jdbcTemplate,
                new ObjectMapper()
        );

        User adminUser = User.builder()
                .id(1L)
                .name("Admin")
                .email("admin@nexora.dev")
                .password("hash")
                .role(Role.ADMIN)
                .build();
        when(userRepository.findByEmail("admin@nexora.dev")).thenReturn(Optional.of(adminUser));
        when(documentRepository.findByContentHash(any())).thenReturn(Optional.empty());
        when(documentRepository.findByFileName("secrets-management.md")).thenReturn(Optional.empty());
        when(documentRepository.saveAndFlush(any(DocumentRecord.class))).thenAnswer(inv -> {
            DocumentRecord record = inv.getArgument(0);
            record.setId(UUID.randomUUID());
            record.setCreatedAt(Instant.now());
            return record;
        });

        String markdown = """
                ---
                document_id: DOC-029
                title: Secrets Management
                classification: CONFIDENTIAL
                allowed_roles: [BACKEND, ADMIN]
                tenant_id: nexora
                ---
                # Secrets Overview

                Standard backend secrets policy.

                <!-- role: ADMIN -->
                ## Root KMS Key
                Only admins can rotate the root KMS key.
                """;

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "secrets-management.md",
                "text/markdown",
                markdown.getBytes(StandardCharsets.UTF_8)
        );

        // Even if caller form passes defaultRole=ADMIN, frontmatter resolves CONFIDENTIAL -> BACKEND
        DocumentSummaryResponse response = documentService.upload(file, Role.ADMIN, "admin@nexora.dev");

        assertEquals(Role.BACKEND, response.defaultRole());

        ArgumentCaptor<List<Document>> chunksCaptor = ArgumentCaptor.forClass(List.class);
        verify(vectorStore).add(chunksCaptor.capture());
        List<Document> chunks = chunksCaptor.getValue();
        assertEquals(2, chunks.size());

        for (Document chunk : chunks) {
            assertFalse(chunk.getText().contains("document_id:"), "Frontmatter must be stripped from embedded text");
            assertFalse(chunk.getText().contains("classification:"), "Frontmatter must be stripped from embedded text");
            assertEquals("DOC-029", chunk.getMetadata().get("externalDocumentId"));
            assertEquals("Secrets Management", chunk.getMetadata().get("title"));
            assertEquals("CONFIDENTIAL", chunk.getMetadata().get("classification"));
            assertEquals("nexora", chunk.getMetadata().get("tenantId"));
        }

        assertEquals("BACKEND", chunks.get(0).getMetadata().get("role"));
        assertEquals("ADMIN", chunks.get(1).getMetadata().get("role"));
    }

    @Test
    void documentServiceUploadRejectsMalformedFrontmatterBeforePersisting() {
        DocumentRepository documentRepository = mock(DocumentRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        VectorStore vectorStore = mock(VectorStore.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

        DocumentService documentService = new DocumentService(
                documentRepository,
                userRepository,
                new MarkdownRoleSplitter(),
                parser,
                vectorStore,
                jdbcTemplate,
                new ObjectMapper()
        );

        User adminUser = User.builder()
                .id(1L)
                .name("Admin")
                .email("admin@nexora.dev")
                .password("hash")
                .role(Role.ADMIN)
                .build();
        when(userRepository.findByEmail("admin@nexora.dev")).thenReturn(Optional.of(adminUser));
        when(documentRepository.findByContentHash(any())).thenReturn(Optional.empty());

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "broken.md",
                "text/markdown",
                "---\nclassification: INVALID_CLASS\n---\n# Broken\n".getBytes(StandardCharsets.UTF_8)
        );

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> documentService.upload(file, Role.INTERN, "admin@nexora.dev")
        );
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verifyNoInteractions(vectorStore);
        verify(documentRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsNonHierarchicalAllowedRolesCombinations() {
        assertBadRequest("---\nclassification: INTERNAL\nallowed_roles: [INTERN]\n---\n# Body\n");
        assertBadRequest("---\nclassification: INTERNAL\nallowed_roles: [INTERN, ADMIN]\n---\n# Body\n");
        assertBadRequest("---\nclassification: INTERNAL\nallowed_roles: [INTERN, BACKEND]\n---\n# Body\n");
        assertBadRequest("---\nclassification: CONFIDENTIAL\nallowed_roles: [BACKEND]\n---\n# Body\n");
    }

    @Test
    void acceptsTrailingWhitespaceOnDelimitersWithLfAndCrlf() {
        String lfWithSpaces = "---   \nclassification: INTERNAL\nallowed_roles: [INTERN, BACKEND, ADMIN]\n--- \t \n# LF Body\n";
        MarkdownFrontmatterParser.ParsedFrontmatter parsedLf = parser.parse(lfWithSpaces).orElseThrow();
        assertEquals(Role.INTERN, parsedLf.effectiveRole());
        assertEquals("# LF Body\n", parsedLf.bodyMarkdown());

        String crlfWithSpaces = "---  \r\nclassification: CONFIDENTIAL\r\nallowed_roles: [BACKEND, ADMIN]\r\n...\t \r\n# CRLF Body\r\n";
        MarkdownFrontmatterParser.ParsedFrontmatter parsedCrlf = parser.parse(crlfWithSpaces).orElseThrow();
        assertEquals(Role.BACKEND, parsedCrlf.effectiveRole());
        assertEquals("# CRLF Body\r\n", parsedCrlf.bodyMarkdown());
    }

    @Test
    void rejectsNonStringScalarValuesForMetadataFields() {
        assertBadRequest("---\nclassification: INTERNAL\ndocument_id: 12345\n---\n# Body\n");
        assertBadRequest("---\nclassification: INTERNAL\ntitle: true\n---\n# Body\n");
        assertBadRequest("---\nclassification: 42\n---\n# Body\n");
        assertBadRequest("---\nclassification: INTERNAL\ntenant_id: 99\n---\n# Body\n");
        assertBadRequest("---\nclassification: INTERNAL\nallowed_roles: [123]\n---\n# Body\n");
    }

    private void assertBadRequest(String rawMarkdown) {
        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> parser.parse(rawMarkdown)
        );
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }
}
