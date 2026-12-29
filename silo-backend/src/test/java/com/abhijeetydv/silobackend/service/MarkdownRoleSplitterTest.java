package com.abhijeetydv.silobackend.service;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownRoleSplitterTest {

    private final MarkdownRoleSplitter splitter = new MarkdownRoleSplitter();

    @Test
    void assignsNormalizedEffectiveRoleUniformlyAcrossAllChunksIncludingDynamicRoles() {
        String md = """
                ## Architecture Overview
                Services communicate over gRPC and Kafka.

                ## Deployment Pipeline
                Deployments run via GitHub Actions to ECS.

                ## On-Call Rotation
                Escalate Sev-1 incidents to the platform lead.
                """;

        UUID docId = UUID.randomUUID();
        List<Document> chunks = splitter.split(md, docId, "eng-handbook.md", "  engineering  ");

        assertEquals(3, chunks.size());

        assertEquals("ENGINEERING", chunks.get(0).getMetadata().get("role"));
        assertEquals("Architecture Overview", chunks.get(0).getMetadata().get("sectionTitle"));
        assertEquals(0, chunks.get(0).getMetadata().get("chunkIndex"));
        assertEquals(docId.toString(), chunks.get(0).getMetadata().get("documentId"));
        assertEquals("eng-handbook.md", chunks.get(0).getMetadata().get("fileName"));

        assertEquals("ENGINEERING", chunks.get(1).getMetadata().get("role"));
        assertEquals("Deployment Pipeline", chunks.get(1).getMetadata().get("sectionTitle"));
        assertEquals(1, chunks.get(1).getMetadata().get("chunkIndex"));

        assertEquals("ENGINEERING", chunks.get(2).getMetadata().get("role"));
        assertEquals("On-Call Rotation", chunks.get(2).getMetadata().get("sectionTitle"));
        assertEquals(2, chunks.get(2).getMetadata().get("chunkIndex"));
    }

    @Test
    void rejectsNullOrBlankEffectiveRole() {
        String md = """
                ## Secret Rotation
                Rotate production keys every 90 days.
                """;
        UUID docId = UUID.randomUUID();

        IllegalArgumentException nullEx = assertThrows(
                IllegalArgumentException.class,
                () -> splitter.split(md, docId, "secrets.md", null));
        assertEquals("Effective role must not be blank", nullEx.getMessage());

        IllegalArgumentException emptyEx = assertThrows(
                IllegalArgumentException.class,
                () -> splitter.split(md, docId, "secrets.md", ""));
        assertEquals("Effective role must not be blank", emptyEx.getMessage());

        IllegalArgumentException whitespaceEx = assertThrows(
                IllegalArgumentException.class,
                () -> splitter.split(md, docId, "secrets.md", "   \t\n  "));
        assertEquals("Effective role must not be blank", whitespaceEx.getMessage());
    }

    @Test
    void inlineRoleMarkersDoNotSplitSectionsOrChangeChunkRoleMetadata() {
        String md = """
                ## Local Setup
                <!-- role: INTERN -->
                Run docker compose up -d.

                <!-- role: BACKEND -->
                ## Staging Debugging
                Use kubectl logs -n staging.

                <!-- role: ADMIN -->
                ## Production Database Reset
                Never run DROP SCHEMA in production.
                """;

        UUID docId = UUID.randomUUID();
        List<Document> chunks = splitter.split(md, docId, "runbook.md", "ADMIN");

        assertEquals(3, chunks.size());

        assertEquals("Local Setup", chunks.get(0).getMetadata().get("sectionTitle"));
        assertEquals("ADMIN", chunks.get(0).getMetadata().get("role"));
        assertEquals(0, chunks.get(0).getMetadata().get("chunkIndex"));
        assertTrue(chunks.get(0).getText().contains("Run docker compose up -d."));

        assertEquals("Staging Debugging", chunks.get(1).getMetadata().get("sectionTitle"));
        assertEquals("ADMIN", chunks.get(1).getMetadata().get("role"));
        assertEquals(1, chunks.get(1).getMetadata().get("chunkIndex"));

        assertEquals("Production Database Reset", chunks.get(2).getMetadata().get("sectionTitle"));
        assertEquals("ADMIN", chunks.get(2).getMetadata().get("role"));
        assertEquals(2, chunks.get(2).getMetadata().get("chunkIndex"));
    }

    @Test
    void ignoresHeadingsInsideBacktickAndTildeCodeBlocks() {
        String md = """
                ## Ingestion Guide
                Example with backticks:

                   ```markdown
                <!-- role: INTERN -->
                # Fake Heading In Backticks
                ~~~
                ```

                Example with tildes:

                ~~~java
                <!-- role: BACKEND -->
                ## Fake Heading In Tildes
                ```
                ~~~

                ## Real Public Section
                Anyone can read this.
                """;

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "guide.md", "ENGINEERING");

        assertEquals(2, chunks.size());
        assertEquals("ENGINEERING", chunks.get(0).getMetadata().get("role"));
        assertEquals("Ingestion Guide", chunks.get(0).getMetadata().get("sectionTitle"));
        assertEquals(0, chunks.get(0).getMetadata().get("chunkIndex"));

        assertEquals("ENGINEERING", chunks.get(1).getMetadata().get("role"));
        assertEquals("Real Public Section", chunks.get(1).getMetadata().get("sectionTitle"));
        assertEquals(1, chunks.get(1).getMetadata().get("chunkIndex"));
    }

    @Test
    void enforcesFenceLengthAndTrailingWhitespaceRulesWhenClosingCodeBlocks() {
        String md = """
                ## Fence Rules
                ````markdown
                ```
                ```` not-a-closing-fence
                ## Still Inside Fence
                `````

                ## After Longer Closing Fence
                Backend-only details.
                """;

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "fences.md", "ADMIN");

        assertEquals(2, chunks.size());
        assertEquals("ADMIN", chunks.get(0).getMetadata().get("role"));
        assertEquals("Fence Rules", chunks.get(0).getMetadata().get("sectionTitle"));

        assertEquals("ADMIN", chunks.get(1).getMetadata().get("role"));
        assertEquals("After Longer Closing Fence", chunks.get(1).getMetadata().get("sectionTitle"));
    }

    @Test
    void unclosedCodeFenceKeepsSubsequentHeadingsInsideBlockUntilEof() {
        String md = """
                ## Unclosed Example
                ```markdown
                ## Should Not Split
                Secret admin text remains in the same section.
                """;

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "unclosed.md", "ADMIN");

        assertEquals(1, chunks.size());
        assertEquals("ADMIN", chunks.get(0).getMetadata().get("role"));
        assertEquals("Unclosed Example", chunks.get(0).getMetadata().get("sectionTitle"));
        assertEquals(0, chunks.get(0).getMetadata().get("chunkIndex"));
    }

    @Test
    void preservesSectionHeadingAndDeterministicChunkIndexAcrossMultipleContinuationChunks() {
        String longBody = "Detailed deployment step verifying database migrations, health checks, and traffic shifting. "
                .repeat(60);
        String md = """
                ## Long Deployment Guide
                %s

                ## Production Rollback
                Short rollback note.
                """.formatted(longBody);

        UUID docId = UUID.randomUUID();
        List<Document> chunks = splitter.split(md, docId, "deploy.md", "BACKEND");

        List<Document> deployChunks = chunks.stream()
                .filter(c -> "Long Deployment Guide".equals(c.getMetadata().get("sectionTitle")))
                .toList();
        assertTrue(deployChunks.size() > 1, "Long section should split into multiple chunks");

        for (int i = 0; i < deployChunks.size(); i++) {
            Document chunk = deployChunks.get(i);
            assertTrue(chunk.getText().startsWith("## Long Deployment Guide"),
                    "Chunk " + i + " must retain section heading");
            assertEquals("BACKEND", chunk.getMetadata().get("role"));
            assertEquals("deploy.md", chunk.getMetadata().get("fileName"));
            assertEquals(docId.toString(), chunk.getMetadata().get("documentId"));
            assertEquals(i, chunk.getMetadata().get("chunkIndex"));
        }

        Document rollbackChunk = chunks.get(chunks.size() - 1);
        assertEquals("Production Rollback", rollbackChunk.getMetadata().get("sectionTitle"));
        assertEquals("BACKEND", rollbackChunk.getMetadata().get("role"));
        assertEquals(chunks.size() - 1, rollbackChunk.getMetadata().get("chunkIndex"));
        assertTrue(rollbackChunk.getText().startsWith("## Production Rollback"));
    }

    @Test
    void preservesNestedH2H3ParentContextAndSameLevelTransitionsWithoutDuplicatingH1() {
        String md = """
                # Redis Errors — Troubleshooting Guide

                ## Scenario 1: Redis Connection Timeout

                ### Problem
                Services cannot connect to Redis.

                ### Step-by-Step Resolution
                Confirm ElastiCache cluster state is available.

                ## Scenario 2: Cache Miss Spike

                ### Step-by-Step Resolution
                Increase cache TTL.
                """;

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "redis-errors.md", "BACKEND");

        assertEquals(3, chunks.size());

        assertEquals("Problem", chunks.get(0).getMetadata().get("sectionTitle"));
        assertTrue(chunks.get(0).getText().startsWith("### Scenario 1: Redis Connection Timeout > Problem"));
        assertFalse(chunks.get(0).getText().contains("Redis Errors — Troubleshooting Guide"));

        assertEquals("Step-by-Step Resolution", chunks.get(1).getMetadata().get("sectionTitle"));
        assertTrue(chunks.get(1).getText().startsWith("### Scenario 1: Redis Connection Timeout > Step-by-Step Resolution"));

        assertEquals("Step-by-Step Resolution", chunks.get(2).getMetadata().get("sectionTitle"));
        assertTrue(chunks.get(2).getText().startsWith("### Scenario 2: Cache Miss Spike > Step-by-Step Resolution"));
    }

    @Test
    void resetsParentHierarchyOnH1AndH2AndPreservesParentBodyContent() {
        String md = """
                # Top Section
                ## Sub Section A
                Parent body text that must be kept.

                ### Child Detail
                Child body text.

                # New Top Section
                ### Direct H3 Under New H1
                Direct child text after H1 reset.
                """;

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "hierarchy.md", "INTERN");

        assertEquals(3, chunks.size());

        assertEquals("Sub Section A", chunks.get(0).getMetadata().get("sectionTitle"));
        assertTrue(chunks.get(0).getText().contains("Parent body text that must be kept."));

        assertEquals("Child Detail", chunks.get(1).getMetadata().get("sectionTitle"));
        assertTrue(chunks.get(1).getText().startsWith("### Sub Section A > Child Detail"));

        assertEquals("Direct H3 Under New H1", chunks.get(2).getMetadata().get("sectionTitle"));
        assertTrue(chunks.get(2).getText().startsWith("### New Top Section > Direct H3 Under New H1"));
        assertFalse(chunks.get(2).getText().contains("Sub Section A"));
    }

    @Test
    void preservesNestedParentContextAcrossContinuationChunksEvenWithInlineRoleComments() {
        String longStep = "Verify security group port 6379 and ElastiCache failover status carefully. ".repeat(55);
        String md = """
                ## Scenario 1: Redis Connection Timeout
                <!-- role: INTERN -->
                ### Step-by-Step Resolution
                %s

                ### Escalation Conditions
                Escalate to Platform Engineering.
                """.formatted(longStep);

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "redis-errors.md", "ADMIN");

        List<Document> resolutionChunks = chunks.stream()
                .filter(c -> "Step-by-Step Resolution".equals(c.getMetadata().get("sectionTitle")))
                .toList();
        assertTrue(resolutionChunks.size() > 1, "Expected multiple continuation chunks");
        for (Document c : resolutionChunks) {
            assertTrue(c.getText().startsWith("### Scenario 1: Redis Connection Timeout > Step-by-Step Resolution"));
            assertEquals("ADMIN", c.getMetadata().get("role"));
        }

        Document escalation = chunks.get(chunks.size() - 1);
        assertEquals("Escalation Conditions", escalation.getMetadata().get("sectionTitle"));
        assertEquals("ADMIN", escalation.getMetadata().get("role"));
        assertTrue(escalation.getText().startsWith("### Scenario 1: Redis Connection Timeout > Escalation Conditions"));
    }

    @Test
    void ignoresHeadingsInsideBacktickAndTildeFencesForHierarchyTracking() {
        String md = """
                ## Real Parent
                ```markdown
                ## Fake Parent Inside Backticks
                ### Fake Child Inside Backticks
                ```

                ~~~markdown
                # Fake H1 Inside Tildes
                ~~~

                ### Real Child
                Real child content.
                """;

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "fences.md", "INTERN");

        assertEquals(2, chunks.size());
        assertEquals("Real Child", chunks.get(1).getMetadata().get("sectionTitle"));
        assertTrue(chunks.get(1).getText().startsWith("### Real Parent > Real Child"));
        assertFalse(chunks.get(1).getText().contains("Fake Parent"));
        assertFalse(chunks.get(1).getText().contains("Fake H1"));
    }

    @Test
    void excludesRevisionHistoryAndRelatedDocumentsIncludingNestedSubsections() {
        String md = """
                # Service Architecture

                ## Overview
                The service handles orders and mentions revision history in prose, which must stay.

                ## Related Documents
                - `database/database-architecture.md`

                ### Internal Links
                - `security/security-overview.md`

                ```markdown
                ## Not Actually A Sibling Heading
                ```

                <!-- role: INTERN -->
                ### Nested Role Marker Inside Excluded Section
                Should also be skipped.

                ## Operations
                Runbook steps live here.

                ### Revision History
                | Version | Date |
                | 1.0 | 2026-12-27 |

                #### Detailed Changelog
                Initial release.

                ## Troubleshooting
                Check database connections.
                """;

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "service.md", "BACKEND");

        assertEquals(3, chunks.size());

        assertEquals("Overview", chunks.get(0).getMetadata().get("sectionTitle"));
        assertTrue(chunks.get(0).getText().contains("mentions revision history in prose"));
        assertEquals("BACKEND", chunks.get(0).getMetadata().get("role"));

        assertEquals("Operations", chunks.get(1).getMetadata().get("sectionTitle"));
        assertTrue(chunks.get(1).getText().contains("Runbook steps live here."));
        assertEquals("BACKEND", chunks.get(1).getMetadata().get("role"));

        assertEquals("Troubleshooting", chunks.get(2).getMetadata().get("sectionTitle"));
        assertTrue(chunks.get(2).getText().contains("Check database connections."));
        assertEquals("BACKEND", chunks.get(2).getMetadata().get("role"));

        for (Document chunk : chunks) {
            assertFalse(chunk.getText().contains("database-architecture.md"));
            assertFalse(chunk.getText().contains("Initial release."));
            assertFalse(chunk.getText().contains("Not Actually A Sibling Heading"));
            assertFalse(chunk.getText().contains("Nested Role Marker Inside Excluded Section"));
        }
    }
}
