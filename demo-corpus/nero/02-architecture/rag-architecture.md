---
title: "RAG Architecture"
document_id: "NERO-02-004"
access_role: "BACKEND"
tenant_id: "nero"
---

# RAG Architecture

## Purpose and Audience

This document describes Silo's retrieval-augmented generation (RAG) pipeline: how documents are embedded, how queries retrieve authorized chunks, how context is constructed, how the language model generates answers, how citations are produced and verified, and how the system abstains when evidence is insufficient.

**Audience:** Backend engineers operating or extending the RAG pipeline.

**Access role:** BACKEND. RAG backend implementation.

## Overview Diagram

```mermaid
flowchart TD
    Q[User question] --> CS[ChatService.ask / streamAsk]
    CS --> RQ[Build retrieval query<br/>+ history follow-up cues]
    RQ --> RC[Role filter set<br/>getAccessibleRoleNames(callerRole)]
    RC --> VS[VectorStoreDocumentRetriever<br/>role IN (...) + threshold 0.50 + topK 8]
    VS --> VS2[(vector_store pgvector<br/>HNSW cosine)]
    VS2 --> RC2[Retrieved Document chunks<br/>already role-filtered]
    RC2 --> CTX[Format context<br/>[chunkId | fileName | sectionTitle]\ntext]
    CTX --> LLM[Spring AI ChatClient<br/>Gemini chat model<br/>system + user prompt]
    LLM --> META[Metadata trailer<br/><<<SILO_META>>>...<<<END_SILO_META>>>]
    META --> CV[buildAuthoritativeCitations<br/>verify chunkIds against retrieved set]
    CV --> ANS[Answer + verified citations]
```

## Retrieval-Time Role Enforcement (Critical Security Boundary)

The single most important security property of Silo's RAG design: **role filtering happens at the vector store, before any document text reaches the language model.**

1. `ChatService.retrieveAuthorizedChunks(question, callerRole)` calls `roleHierarchyService.getAccessibleRoleNames(callerRole)` to compute the transitive set of roles the caller can read.
2. If the set is empty, retrieval returns immediately with no chunks.
3. Otherwise, a `Filter.Expression` is built: `role IN (<accessible roles>)`, or `role = "__NO_ACCESS__"` when empty.
4. `VectorStoreDocumentRetriever` is configured with `similarityThreshold` (0.50), `topK` (8), and the filter expression.
5. PostgreSQL applies the filter during the HNSW similarity search: only chunks whose `role` metadata matches an accessible role are considered.
6. The LLM receives only the filtered chunks in the `<context>` block.

This means an INTERN user can never cause an ADMIN-tagged chunk to be sent to the LLM, regardless of how they phrase the question. See [document-access-enforcement.md](../06-security/document-access-enforcement.md) and [citation-authorization.md](../06-security/citation-authorization.md).

## Configuration

| Property | Default | Meaning |
|---|---|---|
| `silo.rag.similarity-threshold` | 0.50 | Minimum cosine similarity for a chunk to be returned |
| `silo.rag.top-k` | 8 | Maximum chunks retrieved per query |
| `spring.ai.openai.embedding.options.dimensions` | 768 | Embedding vector dimensions |
| `spring.ai.vectorstore.pgvector.distance-type` | COSINE_DISTANCE | Similarity metric |
| `spring.ai.vectorstore.pgvector.index-type` | HNSW | Approximate nearest-neighbor index |
| `spring.ai.openai.chat.options.model` | gemini-2.5-flash | Chat completion model |
| `spring.ai.openai.embedding.options.model` | gemini-embedding-001 | Embedding model |

## ChatService Constants

| Constant | Value | Meaning |
|---|---|---|
| `SNIPPET_MAX_CHARS` | 200 | Citation snippet length |
| `MAX_HISTORY_MESSAGES` | 6 | Max client-supplied history messages |
| `MAX_HISTORY_MESSAGE_CHARS` | 1500 | Max chars per history message |
| `MAX_TOTAL_HISTORY_CHARS` | 4500 | Max total history characters |
| `MAX_RETRIEVAL_QUERY_CHARS` | 500 | Max retrieval query length |
| `STREAM_TIMEOUT_MS` | 120000 | SSE stream timeout |

## The Four Outcomes (System Prompt)

`ChatService.SYSTEM_PROMPT` instructs the model to follow exactly four outcomes based on `<context>`:

1. **Company-relevant with sufficient evidence** — Synthesize an answer across retrieved documents; include a citation for every company-specific claim; abstain if context lacks evidence.
2. **Company-relevant general technical concept** — Only when retrieved context establishes company relevance (or relevance to a parent engineering domain) may the model explain a general concept; explicitly distinguish general explanation, documented implementation (citations required), and undocumented details (state not documented, never invent).
3. **Company-relevant with insufficient evidence** — Set `insufficientContext=true`, answer: "I don't have enough information in the available documentation to answer that reliably.", empty citations.
4. **Unrelated question** — Do not answer from general knowledge; same insufficient-context response.

## Retrieved Evidence vs General Model Knowledge

Silo draws a strict line:

- **Retrieved evidence:** Chunks returned by the vector store, role-filtered, cited by `chunkId`. These are the only basis for company-specific claims.
- **General model knowledge:** The LLM's training knowledge. Silo permits its use only for closely related general technical concepts when retrieved context establishes company relevance, and explicitly forbids using it for endpoints, configurations, credentials, runbooks, or procedures.

Undocumented Nero implementation details must never be invented; the model must state they are not documented.

## Context Construction

`ChatService.formatContext` formats each retrieved chunk as:

```
[chunkId=<uuid> | fileName=<name> | sectionTitle=<title>]
<chunk text>
---
```

`buildUserPrompt` wraps the context (and optional `<conversation_history>`) plus the question:

```
<conversation_history>
[user]: ...
[assistant]: ...
</conversation_history>

<context>
[chunkId=... | fileName=... | sectionTitle=...]
...
</context>

Question: <question>
```

Conversation history is treated as conversational context only, never as authoritative evidence. Previous assistant answers are never treated as verified evidence.

## History Sanitization

Client-supplied history (`ChatRequest.history`) is sanitized by `ChatService.sanitizeHistory`:
- Rejects null roles or blank content (HTTP 400).
- Allows only `user` or `assistant` roles.
- Caps at 6 messages (HTTP 400 if exceeded).
- Truncates each message to 1500 characters.
- Drops oldest messages until total characters ≤ 4500.

## Greeting Short-Circuit

If the question matches `GREETING_PATTERN` (hi, hello, hey, yo, sup, good morning/afternoon/evening, thanks, thank you, help — case-insensitive, optional punctuation), `ChatService` returns a personalized greeting ("Hi <name>! How can I help you?") without any retrieval or LLM call.

## Retrieval Query Building

`buildRetrievalQuery`:
- If no history or the question is longer than 5 words without follow-up cues, uses the question alone.
- If the question contains follow-up cues (`what about`, `how about`, `it`, `that`, `previous`, `table format`, `elaborate`, etc.) and is short, prepends the last two user turns from history.
- Caps the combined query at 500 characters.

## Citation Generation and Verification

### Non-streaming (`ChatService.ask`)

The LLM is asked to emit JSON mapped to `ChatResponse` (answer + citations). The response is parsed into `ChatResponse.class`. Then `buildAuthoritativeCitations` verifies each LLM-cited `chunkId` against the set of actually retrieved chunks:
- Only citations whose `chunkId` exists in `retrievedById` are kept.
- Duplicates are dropped.
- Verified citations include `fileName`, `sectionTitle`, and a 200-char snippet from the source chunk.
- Citations not matching any retrieved chunk are dropped.

### Streaming (`ChatService.streamAsk`)

The LLM is instructed via `STREAMING_SYSTEM_PROMPT` to append a metadata trailer at the end of its response:

```
<<<SILO_META>>>{"insufficientContext":false,"citedChunkIds":["chunk-id-1"]}<<<END_SILO_META>>>
```

`ChatService.parseStreamingResult`:
- Locates the trailer markers.
- Parses the JSON; requires `insufficientContext` boolean and `citedChunkIds` array.
- Throws `IllegalArgumentException` on missing trailer, unclosed trailer, malformed JSON, missing/invalid `insufficientContext`, missing `citedChunkIds`, non-string chunk IDs, or empty prose when not insufficient.
- Verifies cited chunk IDs via `buildAuthoritativeCitations`.

On any parse failure, the stream emits an `error` event ("Failed to generate response.") and completes.

## Abstention

When retrieval returns no chunks, or the LLM sets `insufficientContext=true`, or parsing fails, the response is:
- `status`: `ResponseStatus.INSUFFICIENT_INFORMATION`
- `answer`: "I don't have enough information in the available documentation to answer that reliably."
- `citations`: empty list
- `insufficientContext`: `true`

## Empty Retrieval Handling

If `getAccessibleRoleNames(callerRole)` is empty (caller's role has no accessible roles — possible only if the role is inactive or unknown), retrieval returns an empty list immediately and the insufficient-context response is returned. No vector query is issued.

## Streaming Details

`chatService.streamAsk` returns an `SseEmitter` with a 120-second timeout. Events:
- `token` — JSON `{ "text": "<chunk>" }` as tokens arrive.
- `done` — the final `ChatResponse` JSON.
- `error` — JSON `{ "message": "..." }` on failure.

The frontend (`client.js` `streamChat`) parses SSE frames manually (`event:`/`data:` lines, blank-line separators) and invokes `onToken`, `onDone`, `onError` callbacks.

## Persistence

When `ConversationService` is available and a `conversationId` is provided (or resolved/created), each turn is persisted via `ConversationService.saveTurn`: user message + assistant message (with citations JSON, insufficientContext flag, status, sequence numbers). See [conversation-architecture.md](./conversation-architecture.md).

## Related Documents

- [document-ingestion-pipeline.md](./document-ingestion-pipeline.md) — How documents become chunks.
- [retrieval-and-generation-flow.md](./retrieval-and-generation-flow.md) — Step-by-step flow.
- [citation-and-source-integrity.md](./citation-and-source-integrity.md) — Citation trust model.
- [document-access-enforcement.md](../06-security/document-access-enforcement.md) — Role filtering at retrieval.
- [prompt-injection-defences.md](../06-security/prompt-injection-defences.md) — LLM prompt-injection defenses.
- [chat-api.md](../03-backend/chat-api.md) — Chat endpoint reference.
- [rag-evaluation.md](../09-testing/rag-evaluation.md) — RAG evaluation approach.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java` (SYSTEM_PROMPT, STREAMING_SYSTEM_PROMPT, constants, ask, streamAsk, retrieveAuthorizedChunks, buildAuthoritativeCitations, parseStreamingResult, sanitizeHistory, buildRetrievalQuery, formatContext)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/ChatController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/ChatRequest.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/ChatResponse.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/Citation.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/ResponseStatus.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/config/AiConfig.java`
- `silo-backend/src/main/resources/application.properties` (silo.rag.*, spring.ai.*)
- `silo-frontend/src/api/client.js` (streamChat)
- `silo-frontend/src/components/ChatPanel.jsx`

---
*End of document. Classification: BACKEND — RAG backend implementation.*