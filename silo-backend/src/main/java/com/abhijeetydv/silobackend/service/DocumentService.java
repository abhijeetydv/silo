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
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Handles document ingestion (Markdown & PDF), listing, and deletion across JPA and pgvector.
 */
@Service
@RequiredArgsConstructor
public class DocumentService {

    private final DocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final MarkdownRoleSplitter markdownRoleSplitter;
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

        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename().trim() : "untitled";
        String lowerName = fileName.toLowerCase(Locale.ROOT);
        if (!lowerName.endsWith(".md") && !lowerName.endsWith(".pdf")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only .md and .pdf files are supported");
        }

        Role effectiveRole = defaultRole != null ? defaultRole : Role.ADMIN;
        User uploader = userRepository.findByEmail(uploaderEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Uploader not found"));

        DocumentRecord record = documentRepository.save(DocumentRecord.builder()
                .fileName(fileName)
                .defaultRole(effectiveRole)
                .uploadedBy(uploader)
                .chunkCount(0)
                .build());

        List<Document> chunks = lowerName.endsWith(".md")
                ? parseMarkdown(file, record.getId(), fileName, effectiveRole)
                : parsePdf(file, record.getId(), fileName, effectiveRole);

        if (!chunks.isEmpty()) {
            vectorStore.add(chunks);
        }

        record.setChunkCount(chunks.size());
        return DocumentSummaryResponse.from(documentRepository.save(record));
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

    @Transactional
    public void deleteDocument(UUID documentId) {
        DocumentRecord record = documentRepository.findById(documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));

        vectorStore.delete(new FilterExpressionBuilder()
                .eq("documentId", documentId.toString())
                .build());
        documentRepository.delete(record);
    }

    private List<Document> parseMarkdown(MultipartFile file, UUID documentId, String fileName, Role defaultRole) {
        try {
            String content = new String(file.getBytes(), StandardCharsets.UTF_8);
            return markdownRoleSplitter.split(content, documentId, fileName, defaultRole);
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Failed to read Markdown file", ex);
        }
    }

    private List<Document> parsePdf(MultipartFile file, UUID documentId, String fileName, Role defaultRole) {
        PagePdfDocumentReader reader = new PagePdfDocumentReader(file.getResource());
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
