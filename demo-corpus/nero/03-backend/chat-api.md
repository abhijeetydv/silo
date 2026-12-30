---
title: "Chat API"
document_id: "NERO-03-005"
access_role: "BACKEND"
tenant_id: "nero"
---

# Chat API

## Purpose and Audience

This document details the chat endpoints: non-streaming Q&A and streaming Q&A via Server-Sent Events. It covers request/response structures, authorization, retrieval behavior, citation verification, and failure scenarios.

**Audience:** Backend engineers and frontend engineers integrating chat.

**Access role:** BACKEND. Chat implementation detail.

## Endpoints

| Endpoint | Method | Produces | Auth | Controller |
|---|---|---|---|---|
| `/api/chat` | POST | application/json | Authenticated | `ChatController` |
| `/api/chat/stream` | POST | text/event-stream | Authenticated | `ChatController` |

## POST /api/chat

### Request

`ChatRequest` record:

| Field | Type | Constraints | Default | Description |
|---|---|---|---|---|
| `question` | String | `@NotBlank` | — | User question |
| `history` | List<`ChatMessage`> | `@Size(max=6)` | `[]` | Prior conversation turns |
| `conversationId` | UUID | — | null | Existing conversation or null to create |

`ChatMessage` record: `{ role ("user"\|"assistant"), content }`.

### Response

`ChatResponse` record:

| Field | Type | Description |
|---|---|---|
| `status` | `ResponseStatus` | `ANSWERED`, `INSUFFICIENT_INFORMATION`, or `ACCESS_RESTRICTED` |
| `answer` | String | Assistant answer text |
| `citations` | List<`Citation`> | Verified citations |
| `insufficientContext` | boolean | Whether evidence was insufficient |
| `conversationId` | UUID | Conversation identifier |

### Behavior (`ChatService.ask`)

1. Sanitize history (max 6 messages, 1500 chars each, 4500 chars total).
2. Resolve or create a conversation via `ConversationService`.
3. If the question is a greeting (matches `GREETING_PATTERN`), return a greeting without retrieval.
4. Build a retrieval query (incorporates recent user turns for follow-up cues).
5. Retrieve authorized chunks via `VectorStoreDocumentRetriever` with role filter `role IN (accessible roles)`, `similarityThreshold=0.50`, `topK=8`.
6. If no chunks → insufficient-context response.
7. Format context; call `ChatClient` with `SYSTEM_PROMPT` (four outcomes) and user prompt.
8. If `insufficientContext` → insufficient-context response.
9. Verify citations via `buildAuthoritativeCitations` (drop unverifiable).
10. Persist the turn via `ConversationService.saveTurn`.
11. Return `ChatResponse`.

### Failure Scenarios

| HTTP status | Message | Cause |
|---|---|---|
| 400 | Conversation history must contain at most 6 messages | History too long |
| 400 | Invalid conversation history message | Null role/content or bad role |
| 401 | (servlet) | Not authenticated |
| 403 | (servlet) | Restricted session (must change password) calling non-change-password endpoint |

## POST /api/chat/stream

### Request

Same body as `/api/chat` (`ChatRequest`).

### Response

`text/event-stream` (SSE). Returns an `SseEmitter` with a 120-second timeout.

### Events

| Event | Data | Meaning |
|---|---|---|
| `token` | `{ "text": "..." }` | Incremental answer text |
| `done` | `ChatResponse` JSON | Final response |
| `error` | `{ "message": "..." } | Failure |

### Streaming Behavior (`ChatService.streamAsk`)

1. Sanitize history and resolve/create conversation (same as non-streaming).
2. Create `SseEmitter(STREAM_TIMEOUT_MS)`.
3. Greeting / empty retrieval handled synchronously: token + `done` + `complete`.
4. Otherwise, stream LLM tokens via `chatClient.prompt().system(STREAMING_SYSTEM_PROMPT).user(...).stream().content()`.
5. `streamFromFlux` buffers tokens, detects the `<<<SILO_META>>>...<<<END_SILO_META>>>` trailer, emits `token` events for prose.
6. On completion: `parseStreamingResult` validates the trailer JSON (`insufficientContext` boolean, `citedChunkIds` array), verifies citations, persists the turn, emits `done` + `complete`.
7. On parse failure: emit `error` ("Failed to generate response.") + `complete`.

### Trailer Schema

The LLM must append:

```
<<<SILO_META>>>{"insufficientContext":false,"citedChunkIds":["chunk-id-1"]}<<<END_SILO_META>>>
```

`parseStreamingResult` throws `IllegalArgumentException` on: missing start marker, unclosed end marker, malformed JSON, missing/non-boolean `insufficientContext`, missing/non-array `citedChunkIds`, non-string chunk IDs, or empty prose when not insufficient.

## Frontend Integration

`silo-frontend/src/api/client.js` `streamChat`:
- Uses native `fetch` (not axios) to `POST /api/chat/stream` with the JWT in the `Authorization` header.
- Manually parses SSE frames (`event:`/`data:` lines, blank-line separators).
- Dispatches `onToken`, `onDone`, `onError` callbacks.
- 401 → `triggerUnauthorized()`.
- Missing terminal event → throws "Stream ended unexpectedly."

`silo-frontend/src/components/ChatPanel.jsx`:
- Maintains optimistic assistant message with `streaming: true`.
- Updates message text on each token.
- On `done`, applies final answer, citations, insufficientContext, status.
- Calls `onConversationUpdated` with the returned `conversationId`.

## Related Documents

- [rag-architecture.md](../02-architecture/rag-architecture.md) — RAG design.
- [retrieval-and-generation-flow.md](../02-architecture/retrieval-and-generation-flow.md) — Flow detail.
- [citation-and-source-integrity.md](../02-architecture/citation-and-source-integrity.md) — Citation trust model.
- [conversation-architecture.md](../02-architecture/conversation-architecture.md) — Conversation persistence.
- [streaming-troubleshooting.md](../10-operations/streaming-troubleshooting.md) — Streaming troubleshooting.
- [api-reference.md](./api-reference.md) — Consolidated endpoint list.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/ChatController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ConversationService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/ChatRequest.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/ChatResponse.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/Citation.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/ResponseStatus.java`
- `silo-frontend/src/api/client.js` (streamChat)
- `silo-frontend/src/components/ChatPanel.jsx`

---
*End of document. Classification: BACKEND — chat API.*