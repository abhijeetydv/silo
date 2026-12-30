package com.abhijeetydv.silobackend.maintenance;

import com.abhijeetydv.silobackend.model.DocumentRecord;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.service.MarkdownFrontmatterParser;
import com.abhijeetydv.silobackend.service.MarkdownRoleSplitter;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * One-off maintenance runner to re-chunk existing {@code silo_db} Nexora documents
 * with the updated {@link MarkdownRoleSplitter} while preserving document UUIDs,
 * roles, ownership, timestamps, and {@code contentHash}.
 */
@Component
@ConditionalOnProperty(name = "silo.maintenance.rechunk.enabled", havingValue = "true")
@RequiredArgsConstructor
public class DocumentRechunkMaintenanceRunner implements CommandLineRunner {

    private static final long PACE_DELAY_MS = 6_000L;
    private static final long RATE_LIMIT_BACKOFF_MS = 65_000L;
    private static final int MAX_EMBED_ATTEMPTS = 4;

    private final JdbcTemplate jdbcTemplate;
    private final DocumentRepository documentRepository;
    private final MarkdownFrontmatterParser markdownFrontmatterParser;
    private final MarkdownRoleSplitter markdownRoleSplitter;
    private final VectorStore vectorStore;
    private final TransactionTemplate transactionTemplate;

    @Value("${spring.datasource.url:}")
    private String datasourceUrl;

    @Value("${silo.maintenance.rechunk.dry-run:true}")
    private boolean dryRun;

    @Value("${silo.maintenance.rechunk.corpus-dir:../samples/nexora-company-docs}")
    private String corpusDir;

    @Override
    public void run(String... args) throws Exception {
        verifyTargetDatabaseIsSiloDb();

        Map<String, Path> sourceByFileName = indexSourceMarkdownFiles(Path.of(corpusDir).normalize());
        List<DocumentRecord> records = documentRepository.findAll()
                .stream()
                .sorted(Comparator.comparing(DocumentRecord::getFileName))
                .toList();

        if (records.isEmpty()) {
            throw new IllegalStateException("No DocumentRecord entries found in silo_db.");
        }

        System.out.printf("%n[RECHUNK MAINTENANCE] mode=%s | db=silo_db | records=%d%n",
                dryRun ? "DRY_RUN" : "EXECUTE", records.size());

        int totalOldChunks = 0;
        int totalNewChunks = 0;
        int hashMatches = 0;

        for (int i = 0; i < records.size(); i++) {
            DocumentRecord record = records.get(i);
            Path sourcePath = sourceByFileName.get(record.getFileName());
            if (sourcePath == null) {
                throw new IllegalStateException("No matching source Markdown file for " + record.getFileName());
            }

            String rawMarkdown = Files.readString(sourcePath, StandardCharsets.UTF_8);
            MarkdownFrontmatterParser.ParsedFrontmatter frontmatter = markdownFrontmatterParser.parse(rawMarkdown)
                    .orElseThrow(() -> new IllegalStateException("Missing YAML frontmatter in " + sourcePath));

            String strippedBody = frontmatter.bodyMarkdown().trim() + "\n";
            String rawHash = sha256Hex(rawMarkdown.getBytes(StandardCharsets.UTF_8));
            String strippedHash = sha256Hex(strippedBody.getBytes(StandardCharsets.UTF_8));

            String hashMatchType;
            if (strippedHash.equals(record.getContentHash())) {
                hashMatchType = "MATCH_STRIPPED";
                hashMatches++;
            } else if (rawHash.equals(record.getContentHash())) {
                hashMatchType = "MATCH_RAW";
                hashMatches++;
            } else {
                throw new IllegalStateException("SHA-256 mismatch for " + record.getFileName()
                        + " (record=" + record.getContentHash() + ", stripped=" + strippedHash + ")");
            }

            List<Document> newChunks = markdownRoleSplitter.split(
                    strippedBody, record.getId(), record.getFileName(), record.getDefaultRole().getName());
            attachFrontmatterMetadata(newChunks, frontmatter);

            if (newChunks.isEmpty()) {
                throw new IllegalStateException("Document produced zero retained chunks: " + record.getFileName());
            }

            int oldCount = record.getChunkCount();
            int newCount = newChunks.size();
            totalOldChunks += oldCount;
            totalNewChunks += newCount;

            System.out.printf("  [%02d/%02d] %-34s | id=%s | role=%-7s | %s | chunks: %2d -> %2d (dropped=%2d)%n",
                    i + 1, records.size(), record.getFileName(), record.getId(),
                    record.getDefaultRole(), hashMatchType, oldCount, newCount, oldCount - newCount);

            if (!dryRun) {
                if (i > 0) {
                    Thread.sleep(PACE_DELAY_MS);
                }
                rechunkSingleDocumentTransactionally(record, newChunks);
            }
        }

        System.out.printf("[RECHUNK SUMMARY] docs=%d | hashMatches=%d/%d | oldChunks=%d | newChunks=%d | dropped=%d%n%n",
                records.size(), hashMatches, records.size(), totalOldChunks, totalNewChunks,
                totalOldChunks - totalNewChunks);
    }

    private void rechunkSingleDocumentTransactionally(DocumentRecord record, List<Document> newChunks) {
        transactionTemplate.executeWithoutResult(status -> {
            vectorStore.delete(new FilterExpressionBuilder()
                    .eq("documentId", record.getId().toString())
                    .build());
            addWithRateLimitRetry(newChunks, record.getFileName());
            record.setChunkCount(newChunks.size());
            documentRepository.saveAndFlush(record);
        });
    }

    private void addWithRateLimitRetry(List<Document> chunks, String fileName) {
        for (int attempt = 1; attempt <= MAX_EMBED_ATTEMPTS; attempt++) {
            try {
                vectorStore.add(chunks);
                return;
            } catch (RuntimeException ex) {
                String msg = ex.getMessage();
                boolean rateLimited = msg != null && (msg.contains("429") || msg.contains("RESOURCE_EXHAUSTED"));
                if (!rateLimited || attempt == MAX_EMBED_ATTEMPTS) {
                    throw ex;
                }
                System.out.printf("Rate limited (429) on %s; sleeping %ds before retry %d/%d%n",
                        fileName, RATE_LIMIT_BACKOFF_MS / 1000, attempt + 1, MAX_EMBED_ATTEMPTS);
                try {
                    Thread.sleep(RATE_LIMIT_BACKOFF_MS);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted during rate-limit backoff", ie);
                }
            }
        }
    }

    private void verifyTargetDatabaseIsSiloDb() {
        if (datasourceUrl == null || !datasourceUrl.endsWith("/silo_db") || datasourceUrl.contains("silo_test_db")) {
            throw new IllegalStateException(
                    "ABORTING: Maintenance runner requires spring.datasource.url targeting silo_db, got: " + datasourceUrl);
        }
        String currentDb = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        if (!"silo_db".equals(currentDb)) {
            throw new IllegalStateException("ABORTING: current_database() must be 'silo_db', got: " + currentDb);
        }
    }

    private Map<String, Path> indexSourceMarkdownFiles(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            throw new IllegalStateException("Corpus directory not found: " + root.toAbsolutePath());
        }
        Map<String, Path> byName = new HashMap<>();
        try (Stream<Path> walk = Files.walk(root)) {
            List<Path> files = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".md"))
                    .filter(p -> !root.relativize(p).toString().replace('\\', '/').startsWith("evaluation/"))
                    .toList();
            for (Path file : files) {
                String baseName = file.getFileName().toString();
                if (byName.putIfAbsent(baseName, file) != null) {
                    throw new IllegalStateException("Duplicate source filename: " + baseName);
                }
            }
        }
        return byName;
    }

    private void attachFrontmatterMetadata(
            List<Document> chunks,
            MarkdownFrontmatterParser.ParsedFrontmatter frontmatter
    ) {
        for (Document chunk : chunks) {
            if (frontmatter.externalDocumentId() != null) {
                chunk.getMetadata().put("externalDocumentId", frontmatter.externalDocumentId());
            }
            if (frontmatter.title() != null) {
                chunk.getMetadata().put("title", frontmatter.title());
            }
            if (frontmatter.tenantId() != null) {
                chunk.getMetadata().put("tenantId", frontmatter.tenantId());
            }
        }
    }

    private String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
