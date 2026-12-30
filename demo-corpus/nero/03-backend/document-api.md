---
title: "Document API"
document_id: "NERO-03-004"
access_role: "BACKEND"
tenant_id: "nero"
---

# Document API

## Purpose and Audience

This document details the document endpoints: upload, listing, chunk inspection, and deletion. It covers request/response structures, authorization, validation, and failure scenarios.

**Audience:** Backend engineers and support staff troubleshooting document issues.

**Access role:** BACKEND. Document implementation detail.

## Endpoints

| Endpoint | Method | Auth | Controller |
|---|---|---|---|
| `/api/docs/upload` | POST | ADMIN | `DocumentController` |
| `/api/docs` | GET | Authenticated | `DocumentController` |
| `/api/docs/chunks/{chunkId}` | GET | Authenticated (role) | `DocumentController` |
| `/api/docs/{documentId}` | DELETE | ADMIN | `DocumentController` |

## POST /api/docs/upload

### Request

Multipart form data:

| Part | Type | Required | Description |
|---|---|---|---|
| `file` | MultipartFile | Yes | Markdown file (must end in `.md`) |
| `defaultRole` | String | No | Fallback role when frontmatter lacks `access_role` |

### Response

`DocumentSummaryResponse`:

| Field | Type | Description |
|---|---|---|
| `id` | UUID | Document ID |
| `fileName` | String | Normalized file name |
| `defaultRole` | String | Effective role name |
| `chunkCount` | int | Number of indexed chunks |
| `createdAt` | Instant | Creation timestamp |

HTTP 201 on success.

### Behavior (`DocumentService.upload`)

1. Validates file is non-empty and name ends in `.md` (HTTP 400 otherwise).
2. Normalizes filename (strips path separators; rejects `.`/`..`).
3. Computes SHA-256 content hash.
4. `documentRepository.findByContentHash(contentHash)` — HTTP 409 if duplicate content exists.
5. Parses YAML frontmatter via `MarkdownFrontmatterParser`:
   - `access_role` (optional): must name an active role (`requireActiveRole`).
   - `allowed_roles` is explicitly rejected (HTTP 400).
   - Malformed/unclosed/empty YAML → HTTP 400.
   - `document_id`, `title`, `tenant_id` (optional, strings only).
6. Resolves effective role: frontmatter `access_role` if present, else `defaultRole` parameter (required, HTTP 400 if missing).
7. Splits body via `MarkdownRoleSplitter` into sections and token chunks (500 tokens); zero chunks → HTTP 400.
8. Attaches frontmatter metadata (`externalDocumentId`, `title`, `tenantId`) to chunks.
9. Replacement: if a `DocumentRecord` with the same `fileName` exists, its vector chunks are deleted (`vectorStore.delete` by `documentId`) and the record is deleted, then flushed.
10. Saves `DocumentRecord(fileName, contentHash, defaultRole, uploadedBy, chunkCount)`.
11. Replaces placeholder `documentId` in chunk metadata with the real ID; `vectorStore.add(chunks)`.
12. Returns `DocumentSummaryResponse.from(record)`.

### Failure Scenarios

| HTTP status | Message | Cause |
|---|---|---|
| 400 | Uploaded file must not be empty | Empty/missing file |
| 400 | Only .md files are supported | Non-.md extension |
| 400 | Invalid filename | Path traversal / `.` / `..` |
| 400 | Unclosed YAML frontmatter | Missing closing delimiter |
| 400 | Malformed YAML frontmatter | YAML parse error |
| 400 | Empty YAML frontmatter | Blank YAML block |
| 400 | YAML field must be a string: X | Non-string frontmatter field |
| 400 | YAML allowed_roles is not supported; use access_role | `allowed_roles` key present |
| 400 | Missing or blank YAML field: access_role | Blank access_role |
| 400 | Unknown role: X | Role not in database |
| 409 | Role is inactive: X | Role inactive |
| 400 | defaultRole is required when frontmatter access_role is absent | No role source |
| 400 | Document produced zero indexable chunks | No content to index |
| 409 | Document with identical content already exists | `content_hash` duplicate |
| 403 | (servlet) | Caller is not ADMIN |

## GET /api/docs

### Response

List of `DocumentSummaryResponse` for documents whose `default_role` is in the caller's accessible role set (transitive, via `RoleHierarchyService.getAccessibleRoleNames`).

Empty list if the caller has no accessible roles.

## GET /api/docs/chunks/{chunkId}

### Response

`ChunkDetailResponse`:

| Field | Type | Description |
|---|---|---|
| `chunkId` | String | Chunk UUID |
| `documentId` | String | Parent document UUID |
| `fileName` | String | Source file name |
| `sectionTitle` | String | Section title |
| `role` | String | Chunk's access role |
| `chunkIndex` | Integer | Chunk sequence index |
| `content` | String | Full chunk text |

### Authorization

`DocumentService.getChunkById` queries `vector_store` by ID, reads the `role` metadata field (defaults to `"ADMIN"` if missing), and checks `roleHierarchyService.canAccess(callerRole, chunkRole)`. HTTP 403 "Not authorized to access this chunk" if the caller cannot access the chunk's role.

### Failure Scenarios

| HTTP status | Message | Cause |
|---|---|---|
| 404 | Chunk not found | No row with that ID |
| 403 | Not authorized to access this chunk | Role check failed |

## DELETE /api/docs/{documentId}

### Response

HTTP 204 No Content.

### Behavior

Loads `DocumentRecord` by ID (HTTP 404 if missing). Deletes vector chunks via `vectorStore.delete(filter documentId=...)`, then deletes the record.

### Authorization

Servlet-level: `hasRole("ADMIN")` via `SecurityConfig`.

## Frontend Integration

`silo-frontend/src/components/DocsPanel.jsx`:
- `api.get("/api/docs")` lists accessible documents.
- `api.post("/api/docs/upload", formData)` uploads with `file` and optional `defaultRole`.
- `api.delete("/api/docs/${id}")` deletes with confirmation.
- Only ADMIN sees the upload form and delete buttons.

## Related Documents

- [document-ingestion-pipeline.md](../02-architecture/document-ingestion-pipeline.md) — Ingestion pipeline detail.
- [document-access-enforcement.md](../06-security/document-access-enforcement.md) — Document access enforcement.
- [citation-and-source-integrity.md](../02-architecture/citation-and-source-integrity.md) — Chunk inspection trust model.
- [api-reference.md](./api-reference.md) — Consolidated endpoint list.
- [validation-rules.md](./validation-rules.md) — Validation rules.
- [document-ingestion-troubleshooting.md](../10-operations/document-ingestion-troubleshooting.md) — Troubleshooting.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/DocumentController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/MarkdownFrontmatterParser.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/MarkdownRoleSplitter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/DocumentSummaryResponse.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/ChunkDetailResponse.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/DocumentRecord.java`
- `silo-frontend/src/components/DocsPanel.jsx`

---
*End of document. Classification: BACKEND — document API.*