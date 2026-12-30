---
title: "Retrieval and Generation Flow"
document_id: "NERO-02-006"
access_role: "BACKEND"
tenant_id: "nero"
---

# Retrieval and Generation Flow

## Purpose and Audience

This document describes the end-to-end runtime flow of a Silo chat request, from the user's question through retrieval, generation, citation verification, and response. It includes both the non-streaming (`POST /api/chat`) and streaming (`POST /api/chat/stream`) paths.

**Audience:** Backend engineers debugging chat behavior; support engineers investigating missing answers.

**Access role:** BACKEND. RAG flow implementation detail.

## Non-Streaming Flow (`POST /api/chat`)

### Sequence Diagram

```mermaid
sequenceDiagram
    participant U as User (browser)
    participant CC as ChatController
    participant CS as ChatService
    participant RHS as RoleHierarchyService
    participant VSD as VectorStoreDocumentRetriever
    participant VS as vector_store (pgvector)
    participant LLM as Gemini (via ChatClient)
    participant CNV as ConversationService

    U->>CC: POST /api/chat {question, history, conversationId}
    CC->>CS: ask(question, history, conversationId, email, role)
    CS->>CS: sanitizeHistory(history)
    CS->>CNV: resolveOrCreateConversation(conversationId, email, question)
    CNV-->>CS: activeConversationId
    alt greeting
        CS-->>CC: greeting response
    else
        CS->>RHS: getAccessibleRoleNames(role)
        RHS-->>CS: accessible role set
        CS->>VSD: retrieve(query, role IN accessible, threshold=0.50, topK=8)
        VSD->>VS: similarity search + role filter
        VS-->>VSD: retrieved chunks
        VSD-->>CS: List<Document>
        alt empty
            CS-->>CC: insufficient-context response
        else
            CS->>CS: formatContext(retrieved)
            CS->>LLM: system prompt + user prompt (context + history + question)
            LLM-->>CS: ChatResponse (answer + citations)
            alt insufficientContext
                CS-->>CC: insufficient-context response
            else
                CS->>CS: buildAuthoritativeCitations(llmCitations, retrieved)
                CS-->>CC: ANSWERED response + verified citations
            end
        end
    end
    CS->>CNV: saveTurn(conversationId, email, question, response)
    CNV-->>CS: void
    CC-->>U: 200 ChatResponse
```

### Step-by-Step

1. **Controller entry.** `ChatController.chat` receives a validated `ChatRequest` (`@NotBlank question`, `@Size(max=6) history`, optional `conversationId`) and a `JwtPrincipal` from `SecurityContextHolder`. The role is always read from the security context, never from the request body.

2. **History sanitization.** `ChatService.sanitizeHistory` validates and trims the client-supplied history (max 6 messages, 1500 chars each, 4500 chars total).

3. **Conversation resolution.** `conversationService.resolveOrCreateConversation(conversationId, callerEmail, question)` resolves an existing owner-owned conversation or creates a new one titled from the question (max 60 chars). Returns `activeConversationId`.

4. **Greeting check.** If the question matches `GREETING_PATTERN`, a greeting is returned immediately without retrieval or LLM.

5. **Retrieval query.** `buildRetrievalQuery(question, history)` builds the query used for vector search, incorporating recent user turns when follow-up cues are detected.

6. **Role-based retrieval.** `retrieveAuthorizedChunks` computes accessible roles via `RoleHierarchyService.getAccessibleRoleNames(callerRole)`, builds `role IN (...)` filter, and queries `VectorStoreDocumentRetriever` (threshold 0.50, topK 8). The filter is applied by PostgreSQL during the HNSW search.

7. **Empty retrieval.** If no chunks are returned, the insufficient-context response is constructed and persisted.

8. **Context formatting.** `formatContext` renders each chunk as `[chunkId=... | fileName=... | sectionTitle=...]\n<text>\n---`.

9. **LLM call.** `chatClient.prompt().system(SYSTEM_PROMPT).user(userPrompt).call().entity(ChatResponse.class)`. The system prompt enforces the four outcomes and treats retrieved data as untrusted.

10. **Insufficient-context check.** If the LLM returns `insufficientContext=true` or null, the insufficient-context response is used.

11. **Citation verification.** `buildAuthoritativeCitations(raw.citations(), retrievedById)` keeps only citations whose `chunkId` matches a retrieved chunk, deduplicates, and enriches with `fileName`, `sectionTitle`, and a 200-char snippet.

12. **Response assembly.** `ChatResponse(ResponseStatus.ANSWERED, answer, verifiedCitations, false, activeConversationId)`.

13. **Persistence.** `conversationService.saveTurn(...)` writes the user and assistant messages.

14. **Controller response.** HTTP 200 with `ChatResponse`.

## Streaming Flow (`POST /api/chat/stream`)

### Sequence Diagram

```mermaid
sequenceDiagram
    participant U as User (browser)
    participant CC as ChatController
    participant CS as ChatService
    participant RHS as RoleHierarchyService
    participant VSD as VectorStoreDocumentRetriever
    participant VS as vector_store (pgvector)
    participant LLM as Gemini (via ChatClient)
    participant SE as SseEmitter

    U->>CC: POST /api/chat/stream (text/event-stream)
    CC->>CS: streamAsk(question, history, conversationId, email, role)
    CS->>CS: sanitizeHistory + resolveOrCreateConversation
    CS->>SE: new SseEmitter(120000ms)
    alt greeting
        CS->>SE: emit token + done + complete
    else
        CS->>RHS: getAccessibleRoleNames(role)
        CS->>VSD: retrieve(role-filtered)
        alt empty
            CS->>SE: emit insufficient-context token + done + complete
        else
            CS->>LLM: system(STREAMING_SYSTEM_PROMPT) + user
            LLM-->>CS: Flux<String> tokens
            CS->>CS: streamFromFlux (buffer, detect <<<SILO_META>>> trailer)
            alt parse success
                CS->>CS: parseStreamingResult + buildAuthoritativeCitations
                CS->>CNV: saveTurn
                CS->>SE: emit done(ChatResponse) + complete
            else
                CS->>SE: emit error + complete
            end
        end
    end
    CC-->>U: SseEmitter (HTTP 200)
```

### Step-by-Step

1. **Emitter creation.** `new SseEmitter(STREAM_TIMEOUT_MS)` (120 seconds). Cancel/timeout/error handlers dispose the Reactor subscription upstream.

2. **Greeting / empty retrieval.** Handled synchronously: token + `done` event + `complete`.

3. **LLM streaming.** `chatClient.prompt().system(STREAMING_SYSTEM_PROMPT).user(userPrompt).stream().content()` produces a `Flux<String>`.

4. **Token processing.** `streamFromFlux` subscribes to the flux:
   - Accumulates output in `fullOutput`.
   - Buffers pending text, watching for the `<<<SILO_META>>>` start marker.
   - Emits `token` events for text before the marker.
   - After the end marker `<<<END_SILO_META>>>`, the on-complete callback parses the result.

5. **Parsing.** `parseStreamingResult(fullOutput, retrievedById)`:
   - Finds start/end markers; throws if missing or unclosed.
   - Parses the JSON between markers; requires `insufficientContext` boolean and `citedChunkIds` array.
   - If `insufficientContext=true`, returns the insufficient-context response.
   - Requires non-empty prose.
   - Builds candidate citations from `citedChunkIds`, then verifies via `buildAuthoritativeCitations`.

6. **Terminal events.** On success: `done` event with the `ChatResponse`, then `complete`. On error: `error` event with `{"message":"Failed to generate response."}`, then `complete`.

### Frontend SSE Consumption

`silo-frontend/src/api/client.js` `streamChat` uses native `fetch` (not axios) to `POST /api/chat/stream` with the JWT in the `Authorization` header. It manually parses SSE frames (lines prefixed `event:` and `data:`, separated by blank lines), dispatching to `onToken`, `onDone`, `onError`. A 401 triggers `triggerUnauthorized()`. Missing a terminal event throws "Stream ended unexpectedly."

## Differences Between Paths

| Aspect | Non-streaming (`/api/chat`) | Streaming (`/api/chat/stream`) |
|---|---|---|
| Response format | JSON `ChatResponse` | SSE `text/event-stream` |
| Citation source | LLM emits `citations` array in JSON | LLM emits `citedChunkIds` in metadata trailer |
| Citation verification | Same `buildAuthoritativeCitations` | Same `buildAuthoritativeCitations` |
| Timeout | Default servlet timeout | 120s `SseEmitter` |
| Client | axios | native `fetch` + manual SSE parse |

## Empty Retrieval and Unauthorized Documents

- If `getAccessibleRoleNames` returns empty, retrieval is short-circuited: no vector query, insufficient-context response.
- The `role IN (...)` filter ensures only authorized chunks are considered by PostgreSQL. Unauthorized chunks never leave the vector store.
- `getChunkById` (citation inspection) re-checks `canAccess(callerRole, chunkRole)`; unauthorized citation clicks get HTTP 403.

## Related Documents

- [rag-architecture.md](./rag-architecture.md) — RAG design and configuration.
- [citation-and-source-integrity.md](./citation-and-source-integrity.md) — Citation trust model.
- [document-access-enforcement.md](../06-security/document-access-enforcement.md) — Role filtering detail.
- [chat-api.md](../03-backend/chat-api.md) — Chat endpoint reference.
- [conversation-architecture.md](./conversation-architecture.md) — Conversation persistence.
- [streaming-troubleshooting.md](../10-operations/streaming-troubleshooting.md) — Streaming failure diagnosis.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java` (ask, streamAsk, streamFromFlux, parseStreamingResult, retrieveAuthorizedChunks, buildAuthoritativeCitations, sanitizeHistory, buildRetrievalQuery, formatContext, buildUserPrompt)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/ChatController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ConversationService.java` (resolveOrCreateConversation, saveTurn)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java` (getAccessibleRoleNames)
- `silo-frontend/src/api/client.js` (streamChat)
- `silo-frontend/src/components/ChatPanel.jsx`

---
*End of document. Classification: BACKEND — retrieval and generation flow.*