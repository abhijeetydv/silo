package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.model.RoleEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MarkdownFrontmatterParserTest {

    private RoleHierarchyService roleHierarchyService;
    private MarkdownFrontmatterParser parser;

    @BeforeEach
    void setUp() {
        roleHierarchyService = mock(RoleHierarchyService.class);
        parser = new MarkdownFrontmatterParser(roleHierarchyService);
    }

    @Test
    void returnsEmptyWhenMarkdownHasNoLeadingFrontmatter() {
        String md = """
                # Engineering Runbook
                Standard markdown without YAML frontmatter.
                """;
        assertTrue(parser.parse(md).isEmpty());
        assertTrue(parser.parse("").isEmpty());
        assertTrue(parser.parse(null).isEmpty());
        verifyNoInteractions(roleHierarchyService);
    }

    @Test
    void parsesValidAccessRoleWithNormalizationAndDynamicRolesAndMetadata() {
        RoleEntity devopsRole = RoleEntity.builder()
                .id(10L)
                .name("DEVOPS")
                .displayName("DevOps")
                .active(true)
                .isAdmin(false)
                .build();
        when(roleHierarchyService.requireActiveRole("devops")).thenReturn(devopsRole);

        String md = """
                ---
                document_id: DOC-101
                title: Kubernetes Runbook
                access_role: devops
                tenant_id: nexora
                ---
                # Kubernetes Runbook
                Cluster operations guide.
                """;

        MarkdownFrontmatterParser.ParsedFrontmatter parsed = parser.parse(md).orElseThrow();
        assertEquals("DEVOPS", parsed.accessRole());
        assertEquals("DOC-101", parsed.externalDocumentId());
        assertEquals("Kubernetes Runbook", parsed.title());
        assertEquals("nexora", parsed.tenantId());
        assertTrue(parsed.bodyMarkdown().startsWith("# Kubernetes Runbook"));
        assertFalse(parsed.bodyMarkdown().contains("access_role:"));
        verify(roleHierarchyService).requireActiveRole("devops");
    }

    @Test
    void setsAccessRoleToNullWhenAbsentFromFrontmatter() {
        String md = """
                ---
                title: General Overview
                ---
                # General Overview
                """;

        MarkdownFrontmatterParser.ParsedFrontmatter parsed = parser.parse(md).orElseThrow();
        assertNull(parsed.accessRole());
        assertEquals("General Overview", parsed.title());
        assertNull(parsed.externalDocumentId());
        assertNull(parsed.tenantId());
        verifyNoInteractions(roleHierarchyService);
    }

    @Test
    void doesNotInterpretLegacyClassificationAsAccessRole() {
        String md = """
                ---
                title: Legacy Classified Doc
                classification: RESTRICTED
                ---
                # Legacy Doc
                """;

        MarkdownFrontmatterParser.ParsedFrontmatter parsed = parser.parse(md).orElseThrow();
        assertNull(parsed.accessRole());
        assertEquals("Legacy Classified Doc", parsed.title());
        verifyNoInteractions(roleHierarchyService);
    }

    @Test
    void rejectsUnknownRoleWithBadRequest() {
        when(roleHierarchyService.requireActiveRole("GHOST_ROLE"))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown role: GHOST_ROLE"));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> parser.parse("---\naccess_role: GHOST_ROLE\n---\n# Body\n")
        );
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void rejectsInactiveRoleWithConflict() {
        when(roleHierarchyService.requireActiveRole("DEPRECATED_ROLE"))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Role is inactive: DEPRECATED_ROLE"));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> parser.parse("---\naccess_role: DEPRECATED_ROLE\n---\n# Body\n")
        );
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
    }

    @Test
    void rejectsAllowedRolesWithBadRequest() {
        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> parser.parse("---\naccess_role: BACKEND\nallowed_roles: [BACKEND, ADMIN]\n---\n# Body\n")
        );
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertTrue(ex.getReason() != null && ex.getReason().contains("allowed_roles"));
        verifyNoInteractions(roleHierarchyService);
    }

    @Test
    void stripsUtf8BomBeforeParsingFrontmatter() {
        RoleEntity internRole = RoleEntity.builder()
                .id(1L)
                .name("INTERN")
                .displayName("Intern")
                .active(true)
                .isAdmin(false)
                .build();
        when(roleHierarchyService.requireActiveRole("INTERN")).thenReturn(internRole);

        String withBom = "\uFEFF---\naccess_role: INTERN\n---\n# BOM Doc\n";
        MarkdownFrontmatterParser.ParsedFrontmatter parsed = parser.parse(withBom).orElseThrow();
        assertEquals("INTERN", parsed.accessRole());
        assertEquals("# BOM Doc\n", parsed.bodyMarkdown());
    }

    @Test
    void rejectsUnclosedMalformedEmptyOrInvalidAccessRoleFrontmatterWithBadRequest() {
        assertBadRequest("---");
        assertBadRequest("---\naccess_role: INTERN\n# Missing closing delimiter");
        assertBadRequest("---\n---\n# Empty frontmatter");
        assertBadRequest("---\naccess_role: [unclosed\n---\n# Broken YAML");
        assertBadRequest("---\n- item1\n- item2\n---\n# Non-map YAML");
        assertBadRequest("---\naccess_role: \"\"\n---\n# Blank access_role");
        assertBadRequest("---\naccess_role:\n---\n# Null access_role");
        verifyNoInteractions(roleHierarchyService);
    }

    @Test
    void acceptsTrailingWhitespaceOnDelimitersWithLfAndCrlf() {
        RoleEntity backendRole = RoleEntity.builder()
                .id(2L)
                .name("BACKEND")
                .displayName("Backend")
                .active(true)
                .isAdmin(false)
                .build();
        when(roleHierarchyService.requireActiveRole("BACKEND")).thenReturn(backendRole);

        String lfWithSpaces = "---   \naccess_role: BACKEND\n--- \t \n# LF Body\n";
        MarkdownFrontmatterParser.ParsedFrontmatter parsedLf = parser.parse(lfWithSpaces).orElseThrow();
        assertEquals("BACKEND", parsedLf.accessRole());
        assertEquals("# LF Body\n", parsedLf.bodyMarkdown());

        String crlfWithSpaces = "---  \r\naccess_role: BACKEND\r\n...\t \r\n# CRLF Body\r\n";
        MarkdownFrontmatterParser.ParsedFrontmatter parsedCrlf = parser.parse(crlfWithSpaces).orElseThrow();
        assertEquals("BACKEND", parsedCrlf.accessRole());
        assertEquals("# CRLF Body\r\n", parsedCrlf.bodyMarkdown());
    }

    @Test
    void rejectsNonStringScalarValuesForMetadataAndAccessRoleFields() {
        assertBadRequest("---\ndocument_id: 12345\n---\n# Body\n");
        assertBadRequest("---\ntitle: true\n---\n# Body\n");
        assertBadRequest("---\naccess_role: 42\n---\n# Body\n");
        assertBadRequest("---\ntenant_id: 99\n---\n# Body\n");
        verifyNoInteractions(roleHierarchyService);
    }

    private void assertBadRequest(String rawMarkdown) {
        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> parser.parse(rawMarkdown)
        );
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }
}
