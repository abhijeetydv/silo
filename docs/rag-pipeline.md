[← Back to Silo README](../README.md)

# RAG Pipeline

Silo's Retrieval-Augmented Generation (RAG) pipeline enforces role-based access control prior to LLM prompt construction and grounds every answer in retrieved, verified chunks.

## Pipeline Configuration Defaults

From `silo-backend/src/main/resources/application.properties`:

```properties
spring.ai.openai.base-url=${GEMINI_BASE_URL:https://generativelanguage.googleapis.com/v1beta/openai}
spring.ai.openai.chat.completions-path=/chat/completions
spring.ai.openai.embedding.embeddings-path=/embeddings
spring.ai.openai.chat.options.model=${GEMINI_CHAT_MODEL:gemini-2.5-flash}
spring.ai.openai.embedding.options.model=${GEMINI_EMBEDDING_MODEL:gemini-embedding-001}
spring.ai.openai.embedding.options.dimensions=${VECTOR_DIMENSIONS:768}

spring.ai.vectorstore.pgvector.initialize-schema=false
spring.ai.vectorstore.pgvector.index-type=HNSW
spring.ai.vectorstore.pgvector.distance-type=COSINE_DISTANCE
spring.ai.vectorstore.pgvector.dimensions=${VECTOR_DIMENSIONS:768}

silo.rag.similarity-threshold=0.50
silo.rag.top-k=8
```

## 1. Document Ingestion and Chunking

Ingestion is restricted to `ROLE_ADMIN` (`POST /api/docs/upload`) and accepts Markdown (`.md`) files only:

1. **Frontmatter Parsing (`MarkdownFrontmatterParser`):** Parses optional YAML frontmatter (`access_role`, `tenant_id`, etc.). Multi-role `allowed_roles` is explicitly rejected. If `access_role` is omitted, an explicit upload fallback role is used; the resolved role must exist and be active in `roles`.
2. **Deduplication & Replacement (`DocumentService`):** Computes a SHA-256 `contentHash`. Re-uploading an existing filename replaces the mutable document's vectors and metadata atomically (`403 Forbidden` if `is_immutable = true`).
3. **Section-Aware Splitting (`MarkdownRoleSplitter`):**
   - Splits Markdown by headings (`#`–`######`) while tracking fenced code blocks (`` ``` `` / `~~~`) so headings inside code blocks do not split sections.
   - Excludes non-substantive sections (`revision history`, `related documents`).
   - Applies Spring AI `TokenTextSplitter` (`chunkSize = 500`, `minChunkSizeChars = 100`, `minChunkLengthToEmbed = 10`, `keepSeparator = true`) per section.
   - Stamps every chunk with metadata: `documentId`, `fileName`, `sectionTitle`, `role` (uppercase effective role), and `chunkIndex`.

## 2. Embeddings and Vector Storage

- **Embedding Model:** `gemini-embedding-001` (`768` dimensions by default).
- **Vector Store:** PostgreSQL `vector_store` table (`embedding vector(768)`) indexed with HNSW (`spring_ai_vector_index` using `vector_cosine_ops`).

## 3. Retrieval and Pre-LLM Role Filtering

| Control | Value | Purpose |
|---|---|---|
| `MAX_HISTORY_MESSAGES` | `6` | Maximum client-supplied history turns |
| `MAX_HISTORY_MESSAGE_CHARS` | `1500` | Truncation limit per history message |
| `MAX_TOTAL_HISTORY_CHARS` | `4500` | Total history budget (oldest dropped first) |
| `MAX_RETRIEVAL_QUERY_CHARS` | `500` | Maximum combined query length for follow-ups |
| `silo.rag.top-k` | `8` | Maximum retrieved vector chunks |
| `silo.rag.similarity-threshold` | `0.50` | Minimum cosine similarity score |
| `SNIPPET_MAX_CHARS` | `200` | Verbatim citation snippet length |

1. **Greeting Short-Circuit:** Simple greetings matching `GREETING_PATTERN` return an `ANSWERED` greeting without invoking vector search or Gemini.
2. **History Sanitization (`ChatService.sanitizeHistory`):** Rejects null/blank messages or roles other than `user`/`assistant` with HTTP `400`.
3. **Retrieval Query Construction (`ChatService.buildRetrievalQuery`):** For short questions (`<= 5` words) or follow-up cues (`what about`, `it`, `that`, `elaborate`, etc.), prepends up to `2` recent user turns (capped at `500` chars).
4. **Authorized Role Filter (`ChatService.retrieveAuthorizedChunks`):** Computes `RoleHierarchyService.getAccessibleRoleNames(callerRole)` and passes `role IN (<accessibleRoles>)` (or `role == "__NO_ACCESS__"` if empty) to `VectorStoreDocumentRetriever`.

## 4. Prompt Construction and Generation

If `retrieved` is empty, `ChatService` returns `INSUFFICIENT_INFORMATION` immediately without calling Gemini. Otherwise, chunks are wrapped in `<context>` with `[chunkId=... | fileName=... | sectionTitle=...]` and sanitized history is wrapped in `<conversation_history>`.

- **Synchronous (`POST /api/chat`):** Uses `SYSTEM_PROMPT` and maps output to `ChatResponse`.
- **Streaming (`POST /api/chat/stream`):** Uses `STREAMING_SYSTEM_PROMPT`, streaming clean Markdown prose first and appending a metadata trailer parsed server-side (`parseStreamingResult`):

```text
<<<SILO_META>>>{"insufficientContext":false,"citedChunkIds":["chunk-id-1"]}<<<END_SILO_META>>>
```

## 5. Citation Verification and Response Statuses

- **Authoritative Citations (`ChatService.buildAuthoritativeCitations`):** Maps every returned `chunkId` against `retrievedById`, drops unrecognized or duplicate IDs, and populates `fileName`, `sectionTitle`, and a `200`-character snippet directly from the retrieved `Document` metadata.
- **Response Statuses (`ResponseStatus`):** Although `ResponseStatus` defines `ANSWERED`, `INSUFFICIENT_INFORMATION`, and `ACCESS_RESTRICTED`, `ChatService` emits only `ANSWERED` and `INSUFFICIENT_INFORMATION` (returning `"I don't have enough information in the available documentation to answer that reliably."` with empty citations). Unauthorized topics are filtered out at retrieval time and therefore also return `INSUFFICIENT_INFORMATION`.
