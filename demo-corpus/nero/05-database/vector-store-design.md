---
title: "Vector Store Design"
document_id: "NERO-05-004"
access_role: "BACKEND"
tenant_id: "nero"
---

# Vector Store Design

## Purpose and Audience

This document describes the `vector_store` table: dimensions, distance metric, index type, metadata structure, and how chunks are written, filtered, and deleted.

**Audience:** Backend and DevOps engineers working with the RAG vector store.

**Access role:** BACKEND. Vector store implementation.

## Table Definition (V1)

```sql
CREATE TABLE IF NOT EXISTS vector_store (
    id uuid NOT NULL DEFAULT uuid_generate_v4(),
    content text,
    metadata json,
    embedding vector(768),
    CONSTRAINT vector_store_pkey PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS spring_ai_vector_index
    ON vector_store USING hnsw (embedding vector_cosine_ops);
```

| Column | Type | Description |
|---|---|---|
| `id` | uuid | PK; DEFAULT `uuid_generate_v4()` (requires `uuid-ossp` extension) |
| `content` | text | Chunk text |
| `metadata` | json | Chunk metadata (see below) |
| `embedding` | vector(768) | Dense embedding vector |

Index: `spring_ai_vector_index`, HNSW with `vector_cosine_ops` (cosine distance).

## Configuration

| Property | Default | Source |
|---|---|---|
| `spring.ai.vectorstore.pgvector.initialize-schema` | false | Schema is managed by Flyway (V1), not Spring AI |
| `spring.ai.vectorstore.pgvector.index-type` | HNSW | Approximate nearest-neighbor index |
| `spring.ai.vectorstore.pgvector.distance-type` | COSINE_DISTANCE | Similarity metric |
| `spring.ai.vectorstore.pgvector.dimensions` | 768 | `VECTOR_DIMENSIONS` env var |
| `spring.ai.openai.embedding.options.dimensions` | 768 | Must match vector column |
| `spring.ai.openai.embedding.options.model` | gemini-embedding-001 | Embedding model |
| `silo.rag.similarity-threshold` | 0.50 | Min similarity for retrieval |
| `silo.rag.top-k` | 8 | Max chunks per query |

Dimensions must match between the embedding model output, the `vector(768)` column, and `spring.ai.vectorstore.pgvector.dimensions`.

## Metadata Structure

Each chunk's `metadata` JSON contains:

| Key | Type | Source |
|---|---|---|
| `documentId` | String | UUID of the parent `DocumentRecord` |
| `fileName` | String | Source file name |
| `sectionTitle` | String | Section heading title |
| `role` | String | Effective access role (uppercase) |
| `chunkIndex` | Integer | Sequential chunk index |
| `externalDocumentId` | String | Optional; from frontmatter `document_id` |
| `title` | String | Optional; from frontmatter `title` |
| `tenantId` | String | Optional; from frontmatter `tenant_id` |

The `role` field is the enforcement key: retrieval filters on `role IN (accessible roles)`, and `GET /api/docs/chunks/{chunkId}` checks `canAccess(callerRole, chunkRole)`.

## Write Path

1. `DocumentService.upload` splits the document into chunks via `MarkdownRoleSplitter`.
2. Each chunk is a Spring AI `Document` with text and metadata (`documentId` placeholder, `fileName`, `sectionTitle`, `role`, `chunkIndex`, plus optional frontmatter fields).
3. After the `DocumentRecord` is saved, the placeholder `documentId` is replaced with the real UUID.
4. `vectorStore.add(chunks)` writes rows to `vector_store` (content, metadata JSON, embedding).
5. `DocumentRecord.chunkCount` is set to the number of chunks.

## Replacement Path

When a file with the same `fileName` is re-uploaded:
1. `vectorStore.delete(FilterExpressionBuilder.eq("documentId", existingId))` removes old chunks.
2. `documentRepository.delete(existing)` removes the record.
3. New record and chunks are written as above.

## Deletion Path

`DocumentService.deleteDocument(documentId)`:
1. `vectorStore.delete(FilterExpressionBuilder.eq("documentId", documentId))`.
2. `documentRepository.delete(record)`.

## Retrieval Path

`ChatService.retrieveAuthorizedChunks`:
1. Computes accessible roles via `RoleHierarchyService.getAccessibleRoleNames(callerRole)`.
2. Builds `Filter.Expression`: `role IN (...)` or `role = "__NO_ACCESS__"` if empty.
3. `VectorStoreDocumentRetriever` with `similarityThreshold=0.50`, `topK=8`, and the filter.
4. PostgreSQL applies the role filter during the HNSW cosine search; only matching chunks are returned.

## Inspection Path

`DocumentService.getChunkById(chunkId, callerRole)`:
1. `JdbcTemplate.queryForList("SELECT id::text AS id, content, metadata::text AS metadata FROM vector_store WHERE id = ?", chunkId)`.
2. Parses `metadata` JSON, reads `role` (defaults to `"ADMIN"` if missing).
3. `roleHierarchyService.canAccess(callerRole, chunkRole)` → 403 if denied.

## Maintenance (`NexoraRechunkMaintenanceRunner`)

A `@ConditionalOnProperty(silo.maintenance.rechunk.enabled=true)` `CommandLineRunner` re-chunks existing documents:
- Verifies the target database is `silo_db`.
- Re-parses source Markdown, re-splits with `MarkdownRoleSplitter`, re-embeds.
- Dry-run by default (`silo.maintenance.rechunk.dry-run=true`).
- Rate-limit retry on HTTP 429 (`RESOURCE_EXHAUSTED`) with 65s backoff, up to 4 attempts.
- Paces documents with 6s delay.

## Limitations

- No row-level security; role enforcement is application-layer.
- `vector_store` has no FK to `documents`; orphaned chunks are possible if deletion fails midway (the write and delete are not a single distributed transaction across pgvector and the relational store, though `vectorStore.delete` and `documentRepository.delete` run in the same `@Transactional` method where supported).
- HNSW is approximate; recall is not guaranteed to be 100%.
- Embedding calls are rate-limited by the provider; ingestion may hit 429 errors.

## Related Documents

- [database-schema.md](./database-schema.md) — `vector_store` column definitions.
- [database-architecture.md](../02-architecture/database-architecture.md) — Database architecture.
- [document-ingestion-pipeline.md](../02-architecture/document-ingestion-pipeline.md) — How chunks are produced.
- [rag-architecture.md](../02-architecture/rag-architecture.md) — How chunks are retrieved.
- [document-access-enforcement.md](../06-security/document-access-enforcement.md) — Role filtering.
- [document-ingestion-troubleshooting.md](../10-operations/document-ingestion-troubleshooting.md) — Troubleshooting.

## Source Paths

- `silo-backend/src/main/resources/db/migration/V1__baseline.sql`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java` (`retrieveAuthorizedChunks`, `buildRoleFilter`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/MarkdownRoleSplitter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/maintenance/NexoraRechunkMaintenanceRunner.java`
- `silo-backend/src/main/resources/application.properties`

---
*End of document. Classification: BACKEND — vector store design.*