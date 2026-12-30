---
title: "Document Ingestion Pipeline"
document_id: "NERO-02-005"
access_role: "BACKEND"
tenant_id: "nero"
---

# Document Ingestion Pipeline

## Purpose and Audience

This document describes how Markdown documents are ingested into Silo: validation, frontmatter parsing, role assignment, chunking, deduplication, embedding, storage, replacement, and failure handling.

**Audience:** Backend engineers and support staff troubleshooting ingestion failures.

**Access role:** BACKEND. Backend ingestion implementation.

## Pipeline Diagram

```mermaid
flowchart TD
    UP[POST /api/docs/upload<br/>MultipartFile + optional defaultRole<br/>ADMIN only] --> VAL[Validate file not empty<br/>ends with .md]
    VAL --> HASH[SHA-256 content hash]
    HASH --> DEDUP[findByContentHash<br/>duplicate? → 409 Conflict]
    DEDUP --> FP[MarkdownFrontmatterParser.parse]
    FP --> ROLE[Effective role:<br/>frontmatter access_role? → requireActiveRole<br/>else defaultRole param required → requireActiveRole]
    ROLE --> SPLIT[MarkdownRoleSplitter.split<br/>section split → token chunks (500 tokens)]
    SPLIT --> META[Attach frontmatter metadata<br/>externalDocumentId, title, tenantId]
    META --> EMPTY[Zero chunks? → 400]
    EMPTY --> REPLACE[findByFileName<br/>delete old vectors + record<br/>replacement behavior]
    REPLACE --> SAVE[DocumentRecord.save<br/>fileName, contentHash, defaultRole, uploadedBy, chunkCount]
    SAVE --> VECTOR[vectorStore.add(chunks)<br/>metadata: documentId, fileName, sectionTitle, role, chunkIndex]
    VECTOR --> RES[DocumentSummaryResponse<br/>id, fileName, defaultRole, chunkCount, createdAt]
```

## Endpoint

`POST /api/docs/upload` in `DocumentController`, restricted to `hasRole("ADMIN")` by `SecurityConfig`.

Parameters:
- `file` (MultipartFile, required) — must be a `.md` file.
- `defaultRole` (String, optional) — fallback role when frontmatter has no `access_role`.

## Step-by-Step

### 1. File validation

- File must not be empty (HTTP 400 "Uploaded file must not be empty").
- Filename is normalized (path separators stripped; `.` and `..` rejected).
- Name must end with `.md` (case-insensitive) (HTTP 400 "Only .md files are supported"). No PDF or other formats.

### 2. Content hashing

The file bytes are hashed with SHA-256 (`DocumentService.sha256Hex`, producing a 64-char hex string).

### 3. Duplicate detection

`documentRepository.findByContentHash(contentHash)`:
- If a document with identical content exists, HTTP 409 "Document with identical content already exists".
- A `DataIntegrityViolationException` on save with SQL state `23505` on the `content_hash` constraint is also mapped to 409.

### 4. Frontmatter parsing

`MarkdownFrontmatterParser.parse(rawMarkdown)`:
- Strips a leading BOM (`\uFEFF`).
- Requires the document to start with `---`; otherwise returns `Optional.empty()` (no frontmatter).
- Parses the YAML block between `---` delimiters using SnakeYAML `SafeConstructor`.
- Rejects `allowed_roles` (HTTP 400 "YAML allowed_roles is not supported; use access_role").
- `access_role` (optional): must be a non-blank string; resolved via `roleHierarchyService.requireActiveRole` — must name an active role (HTTP 409 "Role is inactive" or 400 "Unknown role").
- `document_id`, `title`, `tenant_id` (optional): must be strings if present; blank values are treated as absent.
- Malformed or unclosed YAML → HTTP 400.
- Empty YAML block → HTTP 400 "Empty YAML frontmatter".
- Non-string values for string fields → HTTP 400.

Supported frontmatter fields:
| Field | Type | Required | Purpose |
|---|---|---|---|
| `access_role` | string | optional | Document's access role; must be an active role |
| `document_id` | string | optional | External document identifier, stored in chunk metadata |
| `title` | string | optional | Document title, stored in chunk metadata |
| `tenant_id` | string | optional | Tenant identifier, stored in chunk metadata (not enforced) |

### 5. Effective role resolution

- If frontmatter provides `access_role`, that role is used (after `requireActiveRole` validation).
- Otherwise, `defaultRole` request parameter is required (HTTP 400 "defaultRole is required when frontmatter access_role is absent") and validated via `requireActiveRole`.

### 6. Chunking

`MarkdownRoleSplitter.split(bodyMarkdown, placeholderId, fileName, effectiveRole)`:

**Section splitting:** The Markdown is parsed line by line:
- Heading lines (`#{1,6} `) start new sections. The previous section's buffer is flushed.
- Sections titled "revision history" or "related documents" (case-insensitive) are excluded entirely, including nested deeper headings.
- Code fences (``` or ~~~) are tracked; content inside fences is preserved but headings inside fences are ignored.
- Each section gets a `sectionTitle` and an enriched `headingLine` built from ancestor headings (`buildContextHeadingLine`, e.g., `### Parent > Child > Current`).

**Token chunking:** Each section is split by `TokenTextSplitter` with:
- `chunkSize` = 500 tokens
- `minChunkSizeChars` = 100
- `minChunkLengthToEmbed` = 10
- `keepSeparator` = true

**Metadata per chunk:**
| Metadata key | Value |
|---|---|
| `documentId` | Placeholder UUID string (replaced with real ID after save) |
| `fileName` | Normalized file name |
| `sectionTitle` | Section heading title |
| `role` | Effective role name (uppercase) |
| `chunkIndex` | Sequential integer across chunks |

If frontmatter is present, `externalDocumentId`, `title`, and `tenantId` are attached to every chunk's metadata.

Zero chunks → HTTP 400 "Document produced zero indexable chunks".

### 7. Replacement behavior

If a `DocumentRecord` with the same `fileName` already exists:
- `vectorStore.delete` with filter `documentId = <existing id>` removes the old chunks.
- `documentRepository.delete(existing)` removes the record.
- `flush()` is called.

Then the new record is saved via `documentRepository.saveAndFlush(...)`:
- `fileName`, `contentHash`, `defaultRole` (RoleEntity), `uploadedBy` (User), `chunkCount`.
- `id` is generated (UUID).
- On `DataIntegrityViolationException` with `content_hash` unique violation → HTTP 409.

### 8. Vector write

The placeholder `documentId` in chunk metadata is replaced with the saved record's UUID, then `vectorStore.add(chunks)` writes embeddings to `vector_store` (content, metadata JSON, `embedding vector(768)`).

### 9. Response

`DocumentSummaryResponse.from(record)` returns `id`, `fileName`, `defaultRole` (role name), `chunkCount`, `createdAt` with HTTP 201.

## Failure Handling

| Failure | Response | Cause |
|---|---|---|
| Empty file | 400 | `file == null || file.isEmpty()` |
| Non-`.md` file | 400 | Name doesn't end with `.md` |
| Invalid filename | 400 | Path traversal, `.`, `..` |
| Duplicate content | 409 | `content_hash` unique constraint |
| Bad frontmatter YAML | 400 | Unclosed, malformed, empty, non-string fields |
| `allowed_roles` in frontmatter | 400 | Explicitly unsupported |
| Inactive/unknown `access_role` | 400/409 | `requireActiveRole` |
| Missing `defaultRole` (no frontmatter role) | 400 | Required fallback |
| Zero chunks | 400 | No indexable content produced |
| DB unique violation | 409 | `content_hash` collision |

## Frontmatter Parser Notes

`MarkdownFrontmatterParser` is the single authority on frontmatter. It:
- Uses `^---[ \t]*\r?\n` to detect the opening delimiter.
- Uses `^(?:---|\.\.\.)[ \t]*\r?$` to detect the closing delimiter (`---` or `...`).
- Requires a non-blank YAML map.
- Validates `access_role` against the live role table (role must exist and be active).

This parser is also used by `NexoraRechunkMaintenanceRunner` for maintenance re-chunking.

## Related Documents

- [document-api.md](../03-backend/document-api.md) — Upload endpoint reference.
- [rag-architecture.md](./rag-architecture.md) — How chunks are retrieved.
- [validation-rules.md](../03-backend/validation-rules.md) — Validation details.
- [markdown-only-ingestion ADR](../11-decisions-and-incidents/adr-002-markdown-only-ingestion.md) — Decision record for Markdown-only ingestion.
- [document-ingestion-troubleshooting.md](../10-operations/document-ingestion-troubleshooting.md) — Troubleshooting.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/DocumentController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/MarkdownFrontmatterParser.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/MarkdownRoleSplitter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/DocumentRecord.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/repository/DocumentRepository.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/maintenance/NexoraRechunkMaintenanceRunner.java`
- `silo-frontend/src/components/DocsPanel.jsx`

---
*End of document. Classification: BACKEND — ingestion implementation.*