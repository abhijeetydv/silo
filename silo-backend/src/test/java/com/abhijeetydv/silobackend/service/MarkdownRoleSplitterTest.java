package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.model.Role;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownRoleSplitterTest {

    private final MarkdownRoleSplitter splitter = new MarkdownRoleSplitter();

    @Test
    void splitsMarkdownByInlineRoleMarkersAndSectionHeaders() {
        String md = """
                ## Local Setup
                <!-- role: INTERN -->
                Run docker compose up -d to start Postgres locally.

                <!-- role: BACKEND -->
                ## Staging Debugging
                Use kubectl logs -n staging to inspect API pods.

                <!-- role: ADMIN -->
                ## Production Database Reset
                Never run DROP SCHEMA in production without a snapshot.
                """;

        UUID docId = UUID.randomUUID();
        List<Document> chunks = splitter.split(md, docId, "runbook.md", Role.ADMIN);

        assertEquals(3, chunks.size());

        assertEquals("INTERN", chunks.get(0).getMetadata().get("role"));
        assertEquals("Local Setup", chunks.get(0).getMetadata().get("sectionTitle"));
        assertEquals(0, chunks.get(0).getMetadata().get("chunkIndex"));
        assertEquals(docId.toString(), chunks.get(0).getMetadata().get("documentId"));

        assertEquals("BACKEND", chunks.get(1).getMetadata().get("role"));
        assertEquals("Staging Debugging", chunks.get(1).getMetadata().get("sectionTitle"));
        assertEquals(1, chunks.get(1).getMetadata().get("chunkIndex"));

        assertEquals("ADMIN", chunks.get(2).getMetadata().get("role"));
        assertEquals("Production Database Reset", chunks.get(2).getMetadata().get("sectionTitle"));
        assertEquals(2, chunks.get(2).getMetadata().get("chunkIndex"));
    }

    @Test
    void defaultsToAdminWhenDefaultRoleIsNull() {
        String md = """
                ## Secret Rotation
                Rotate production keys every 90 days.
                """;

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "secrets.md", null);

        assertEquals(1, chunks.size());
        assertEquals("ADMIN", chunks.get(0).getMetadata().get("role"));
        assertEquals("Secret Rotation", chunks.get(0).getMetadata().get("sectionTitle"));
    }

    @Test
    void untaggedSectionAfterInternSectionRevertsToDocumentFallbackRole() {
        String md = """
                <!-- role: INTERN -->
                ## Onboarding
                Welcome to local dev setup.

                ## Production Secrets
                Only admins may rotate production vault keys.
                """;

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "runbook.md", Role.ADMIN);

        assertEquals(2, chunks.size());
        assertEquals("INTERN", chunks.get(0).getMetadata().get("role"));
        assertEquals("Onboarding", chunks.get(0).getMetadata().get("sectionTitle"));

        assertEquals("ADMIN", chunks.get(1).getMetadata().get("role"));
        assertEquals("Production Secrets", chunks.get(1).getMetadata().get("sectionTitle"));
    }

    @Test
    void ignoresRoleMarkersAndHeadingsInsideBacktickAndTildeCodeBlocks() {
        String md = """
                <!-- role: ADMIN -->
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

                <!-- role: INTERN -->
                ## Real Public Section
                Anyone can read this.
                """;

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "guide.md", Role.ADMIN);

        assertEquals(2, chunks.size());
        assertEquals("ADMIN", chunks.get(0).getMetadata().get("role"));
        assertEquals("Ingestion Guide", chunks.get(0).getMetadata().get("sectionTitle"));

        assertEquals("INTERN", chunks.get(1).getMetadata().get("role"));
        assertEquals("Real Public Section", chunks.get(1).getMetadata().get("sectionTitle"));
    }

    @Test
    void enforcesFenceLengthAndTrailingWhitespaceRulesWhenClosingCodeBlocks() {
        String md = """
                <!-- role: ADMIN -->
                ## Fence Rules
                ````markdown
                <!-- role: INTERN -->
                ```
                ```` not-a-closing-fence
                ## Still Inside Fence
                `````

                <!-- role: BACKEND -->
                ## After Longer Closing Fence
                Backend-only details.
                """;

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "fences.md", Role.ADMIN);

        assertEquals(2, chunks.size());
        assertEquals("ADMIN", chunks.get(0).getMetadata().get("role"));
        assertEquals("Fence Rules", chunks.get(0).getMetadata().get("sectionTitle"));

        assertEquals("BACKEND", chunks.get(1).getMetadata().get("role"));
        assertEquals("After Longer Closing Fence", chunks.get(1).getMetadata().get("sectionTitle"));
    }

    @Test
    void unclosedCodeFenceKeepsSubsequentMarkersAndHeadingsInsideBlockUntilEof() {
        String md = """
                <!-- role: ADMIN -->
                ## Unclosed Example
                ```markdown
                <!-- role: INTERN -->
                ## Should Not Split Or Downgrade
                Secret admin text remains admin.
                """;

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "unclosed.md", Role.ADMIN);

        assertEquals(1, chunks.size());
        assertEquals("ADMIN", chunks.get(0).getMetadata().get("role"));
        assertEquals("Unclosed Example", chunks.get(0).getMetadata().get("sectionTitle"));
    }

    @Test
    void preservesSectionHeadingAcrossMultipleContinuationChunks() {
        String longBody = "Detailed deployment step verifying database migrations, health checks, and traffic shifting. "
                .repeat(60);
        String md = """
                <!-- role: BACKEND -->
                ## Long Deployment Guide
                %s

                <!-- role: ADMIN -->
                ## Production Rollback
                Short rollback note.
                """.formatted(longBody);

        UUID docId = UUID.randomUUID();
        List<Document> chunks = splitter.split(md, docId, "deploy.md", Role.ADMIN);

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
        assertEquals("ADMIN", rollbackChunk.getMetadata().get("role"));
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

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "redis-errors.md", Role.BACKEND);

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

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "hierarchy.md", Role.INTERN);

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
    void preservesNestedParentContextAcrossContinuationChunksAndRoleMarkers() {
        String longStep = "Verify security group port 6379 and ElastiCache failover status carefully. ".repeat(55);
        String md = """
                ## Scenario 1: Redis Connection Timeout
                <!-- role: BACKEND -->
                ### Step-by-Step Resolution
                %s

                ### Escalation Conditions
                Escalate to Platform Engineering.
                """.formatted(longStep);

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "redis-errors.md", Role.ADMIN);

        List<Document> resolutionChunks = chunks.stream()
                .filter(c -> "Step-by-Step Resolution".equals(c.getMetadata().get("sectionTitle")))
                .toList();
        assertTrue(resolutionChunks.size() > 1, "Expected multiple continuation chunks");
        for (Document c : resolutionChunks) {
            assertTrue(c.getText().startsWith("### Scenario 1: Redis Connection Timeout > Step-by-Step Resolution"));
            assertEquals("BACKEND", c.getMetadata().get("role"));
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

        List<Document> chunks = splitter.split(md, UUID.randomUUID(), "fences.md", Role.INTERN);

        assertEquals(2, chunks.size());
        assertEquals("Real Child", chunks.get(1).getMetadata().get("sectionTitle"));
        assertTrue(chunks.get(1).getText().startsWith("### Real Parent > Real Child"));
        assertFalse(chunks.get(1).getText().contains("Fake Parent"));
        assertFalse(chunks.get(1).getText().contains("Fake H1"));
    }
}
