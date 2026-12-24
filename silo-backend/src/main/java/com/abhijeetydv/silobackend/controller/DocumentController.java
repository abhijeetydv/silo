package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.dto.ChunkDetailResponse;
import com.abhijeetydv.silobackend.dto.DocumentSummaryResponse;
import com.abhijeetydv.silobackend.model.Role;
import com.abhijeetydv.silobackend.security.JwtService.JwtPrincipal;
import com.abhijeetydv.silobackend.service.DocumentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * Document upload, listing, and deletion endpoints.
 */
@RestController
@RequestMapping("/api/docs")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentService documentService;

    @PostMapping("/upload")
    public ResponseEntity<DocumentSummaryResponse> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "defaultRole", required = false) Role defaultRole,
            @AuthenticationPrincipal JwtPrincipal principal) {
        DocumentSummaryResponse response = documentService.upload(file, defaultRole, principal.email());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<DocumentSummaryResponse>> list(@AuthenticationPrincipal JwtPrincipal principal) {
        return ResponseEntity.ok(documentService.listAccessible(principal.role()));
    }

    @GetMapping("/chunks/{chunkId}")
    public ResponseEntity<ChunkDetailResponse> getChunk(
            @PathVariable UUID chunkId,
            @AuthenticationPrincipal JwtPrincipal principal) {
        return ResponseEntity.ok(documentService.getChunkById(chunkId, principal.role()));
    }

    @DeleteMapping("/{documentId}")
    public ResponseEntity<Void> delete(@PathVariable UUID documentId) {
        documentService.deleteDocument(documentId);
        return ResponseEntity.noContent().build();
    }
}
