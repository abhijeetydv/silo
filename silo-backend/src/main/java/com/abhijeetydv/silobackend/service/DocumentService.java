package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.ChunkDetailResponse;
import com.abhijeetydv.silobackend.dto.DocumentSummaryResponse;
import com.abhijeetydv.silobackend.model.DocumentRecord;
import com.abhijeetydv.silobackend.model.Role;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Handles document ingestion (Markdown & PDF), deduplication, replacement, listing, and deletion.
 */
@Service
@RequiredArgsConstructor
public class DocumentService {

    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";

    private final DocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final MarkdownRoleSplitter markdownRoleSplitter;
    private final MarkdownFrontmatterParser markdownFrontmatterParser;
    private final VectorStore vectorStore;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    private final TokenTextSplitter pdfSplitter = TokenTextSplitter.builder()
            .withChunkSize(500)
            .withMinChunkSizeChars(100)
            .withMinChunkLengthToEmbed(10)
            .withKeepSeparator(true)
            .build();

    @Transactional
    public DocumentSummaryResponse upload(MultipartFile file, Role defaultRole, String uploaderEmail) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uploaded file must not be empty");
        }

        String fileName = normalizeFileName(file.getOriginalFilename());
        String lowerName = fileName.toLowerCase(Locale.ROOT);
        if (!lowerName.endsWith(".md") && !lowerName.endsWith(".pdf")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only .md and .pdf files are supported");
        }

        byte[] bytes = readBytes(file);
        String contentHash = sha256Hex(bytes);

        Role effectiveRole = defaultRole != null ? defaultRole : Role.ADMIN;
        User uploader = userRepository.findByEmail(uploaderEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Uploader not found"));

        if (documentRepository.findByContentHash(contentHash).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Document with identical content already exists");
        }

        UUID placeholderId = UUID.randomUUID();
        List<Document> chunks;
        if (lowerName.endsWith(".md")) {
            String rawMarkdown = new String(bytes, StandardCharsets.UTF_8);
            MarkdownFrontmatterParser.ParsedFrontmatter frontmatter = markdownFrontmatterParser.parse(rawMarkdown)
                    .orElse(null);
            if (frontmatter != null) {
                effectiveRole = frontmatter.effectiveRole();
                chunks = markdownRoleSplitter.split(frontmatter.bodyMarkdown(), placeholderId, fileName, effectiveRole);
                attachFrontmatterMetadata(chunks, frontmatter);
            } else {
                chunks = markdownRoleSplitter.split(rawMarkdown, placeholderId, fileName, effectiveRole);
            }
        } else {
            chunks = parsePdf(bytes, placeholderId, fileName, effectiveRole);
        }

        if (chunks.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Document produced zero indexable chunks");
        }

        documentRepository.findByFileName(fileName).ifPresent(existing -> {
            vectorStore.delete(new FilterExpressionBuilder()
                    .eq("documentId", existing.getId().toString())
                    .build());
            documentRepository.delete(existing);
            documentRepository.flush();
        });

        DocumentRecord record;
        try {
            record = documentRepository.saveAndFlush(DocumentRecord.builder()
                    .fileName(fileName)
                    .contentHash(contentHash)
                    .defaultRole(effectiveRole)
                    .uploadedBy(uploader)
                    .chunkCount(chunks.size())
                    .build());
        } catch (DataIntegrityViolationException ex) {
            if (isContentHashUniqueViolation(ex)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Document with identical content already exists", ex);
            }
            throw ex;
        }

        String documentId = record.getId().toString();
        for (Document chunk : chunks) {
            chunk.getMetadata().put("documentId", documentId);
        }
        vectorStore.add(chunks);

        return DocumentSummaryResponse.from(record);
    }

    @Transactional(readOnly = true)
    public List<DocumentSummaryResponse> listAccessible(Role callerRole) {
        return documentRepository.findByDefaultRoleInOrderByCreatedAtDesc(callerRole.allowedRoles())
                .stream()
                .map(DocumentSummaryResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ChunkDetailResponse getChunkById(UUID chunkId, Role callerRole) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id::text AS id, content, metadata::text AS metadata FROM vector_store WHERE id = ?",
                chunkId);

        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Chunk not found");
        }

        Map<String, Object> row = rows.get(0);
        Map<String, Object> metadata = parseMetadata((String) row.get("metadata"));

        String roleValue = String.valueOf(metadata.getOrDefault("role", Role.ADMIN.name()));
        Role chunkRole = Role.valueOf(roleValue);
        if (!callerRole.canAccess(chunkRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to access this chunk");
        }

        Integer chunkIndex = metadata.get("chunkIndex") instanceof Number n ? n.intValue() : null;
        return new ChunkDetailResponse(
                (String) row.get("id"),
                String.valueOf(metadata.getOrDefault("documentId", "")),
                String.valueOf(metadata.getOrDefault("fileName", "")),
                String.valueOf(metadata.getOrDefault("sectionTitle", "")),
                chunkRole.name(),
                chunkIndex,
                (String) row.get("content"));
    }

    @Transactional
    public void deleteDocument(UUID documentId) {
        DocumentRecord record = documentRepository.findById(documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));

        vectorStore.delete(new FilterExpressionBuilder()
                .eq("documentId", documentId.toString())
                .build());
        documentRepository.delete(record);
    }

    private String normalizeFileName(String originalFilename) {
        if (originalFilename == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Filename must not be empty");
        }
        int lastSlash = Math.max(originalFilename.lastIndexOf('/'), originalFilename.lastIndexOf('\\'));
        String baseName = (lastSlash >= 0 ? originalFilename.substring(lastSlash + 1) : originalFilename).trim();
        if (baseName.isEmpty() || ".".equals(baseName) || "..".equals(baseName)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid filename");
        }
        return baseName;
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Failed to read uploaded file", ex);
        }
    }

    private String sha256Hex(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private boolean isContentHashUniqueViolation(DataIntegrityViolationException ex) {
        Throwable cause = ex;
        while (cause != null) {
            if (cause instanceof SQLException sqlEx && UNIQUE_VIOLATION_SQL_STATE.equals(sqlEx.getSQLState())) {
                String msg = sqlEx.getMessage();
                return msg == null || msg.contains("content_hash");
            }
            cause = cause.getCause();
        }
        return false;
    }

    private Map<String, Object> parseMetadata(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (IOException ex) {
            return Map.of();
        }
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
            if (frontmatter.classification() != null) {
                chunk.getMetadata().put("classification", frontmatter.classification());
            }
            if (frontmatter.tenantId() != null) {
                chunk.getMetadata().put("tenantId", frontmatter.tenantId());
            }
        }
    }

    private List<Document> parsePdf(byte[] bytes, UUID documentId, String fileName, Role defaultRole) {
        PagePdfDocumentReader reader = new PagePdfDocumentReader(new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return fileName;
            }
        });
        List<Document> pages = reader.read();
        List<Document> result = new ArrayList<>();
        int chunkIndex = 0;

        for (Document page : pages) {
            Object pageNum = page.getMetadata().getOrDefault("page_number", "1");
            String sectionTitle = "Page " + pageNum;
            for (Document chunk : pdfSplitter.split(page)) {
                String text = chunk.getText();
                if (text == null || text.isBlank()) {
                    continue;
                }
                Map<String, Object> metadata = new HashMap<>();
                metadata.put("documentId", documentId.toString());
                metadata.put("fileName", fileName);
                metadata.put("sectionTitle", sectionTitle);
                metadata.put("role", defaultRole.name());
                metadata.put("chunkIndex", chunkIndex++);
                result.add(new Document(text, metadata));
            }
        }
        return result;
    }
}
