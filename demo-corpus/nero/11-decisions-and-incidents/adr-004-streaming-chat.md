---
title: "ADR-004: Streaming Chat via SSE"
document_id: "NERO-11-004"
access_role: "BACKEND"
tenant_id: "nero"
---

# ADR-004: Streaming Chat via SSE

## Status

**Verified.** The implementation streams chat responses via `SseEmitter` at `POST /api/chat/stream`, contradicting `docs/PRD.md` which lists streaming as a non-goal.

## Context

`docs/PRD.md` §4 lists "Streaming token-by-token responses" as a non-goal, prioritizing reliable structured JSON output. The implemented system provides both: a non-streaming `POST /api/chat` and a streaming `POST /api/chat/stream`.

## Decision

Chat responses stream via Server-Sent Events using Spring's `SseEmitter`. The LLM emits a metadata trailer `<<<SILO_META>>>...<<<END_SILO_META>>>` containing `insufficientContext` and `citedChunkIds`, which `ChatService.parseStreamingResult` verifies. The frontend consumes SSE via native `fetch` with manual frame parsing.

## Consequences

### Positive
- Users see answers incrementally rather than waiting for full generation.
- Citations are carried in a structured trailer and verified before display.

### Negative
- Streaming adds complexity (trailer parsing, timeout handling, partial-failure recovery).
- The frontend must handle SSE manually rather than through axios.
- `STREAM_TIMEOUT_MS` is 120 seconds.

## Related Documents

- [chat-api.md](../03-backend/chat-api.md)
- [retrieval-and-generation-flow.md](../02-architecture/retrieval-and-generation-flow.md)
- [rag-architecture.md](../02-architecture/rag-architecture.md)
- [chat-interface.md](../04-frontend/chat-interface.md)
- [streaming-troubleshooting.md](../10-operations/streaming-troubleshooting.md)

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/ChatController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java`
- `silo-frontend/src/api/client.js` (`streamChat`)
- `silo-frontend/src/components/ChatPanel.jsx`
- `docs/PRD.md` (lists streaming as a non-goal — inaccurate relative to implementation)

---
*End of document. Classification: BACKEND — ADR. Verified against implementation.*