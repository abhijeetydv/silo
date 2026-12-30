---
title: "Streaming Troubleshooting"
document_id: "NERO-10-007"
access_role: "BACKEND"
tenant_id: "nero"
---

# Streaming Troubleshooting

## Purpose and Audience

This document describes how to troubleshoot SSE streaming chat failures.

**Audience:** Backend and frontend engineers.

**Access role:** BACKEND. Streaming troubleshooting.

## Streaming Failures

| Symptom | Likely cause | Action |
|---|---|---|
| "Stream ended unexpectedly" | No terminal SSE event (`done`/`error`) | Check backend logs; connection dropped before completion |
| 401 on `/api/chat/stream` | Session expired or invalid JWT | Sign in again |
| Streaming stops mid-answer | `STREAM_TIMEOUT_MS` (120s) exceeded | Check LLM latency; consider shorter questions |
| No tokens, then error | LLM call failed | Check `GEMINI_API_KEY`, backend logs |

## Frontend SSE Parsing

`silo-frontend/src/api/client.js` `streamChat` manually parses SSE frames. Malformed frames or missing `data:` lines cause parse failures.

## Backend

`ChatService.streamAsk` returns `SseEmitter(120000)`. On parse failure of the metadata trailer, it emits `error` ("Failed to generate response.") and completes.

## Related Documents

- [chat-api.md](../03-backend/chat-api.md)
- [retrieval-and-generation-flow.md](../02-architecture/retrieval-and-generation-flow.md)
- [rag-architecture.md](../02-architecture/rag-architecture.md)

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java` (`streamAsk`, `streamFromFlux`, `parseStreamingResult`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/ChatController.java`
- `silo-frontend/src/api/client.js` (`streamChat`)
- `silo-frontend/src/components/ChatPanel.jsx`

---
*End of document. Classification: BACKEND — streaming troubleshooting.*