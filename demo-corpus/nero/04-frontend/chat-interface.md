---
title: "Chat Interface"
document_id: "NERO-04-004"
access_role: "FRONTEND"
tenant_id: "nero"
---

# Chat Interface

## Purpose and Audience

This document describes the Silo chat UI: the composer, streaming behavior, message rendering, citations, and conversation management.

**Audience:** Frontend engineers and support staff.

**Access role:** FRONTEND. Frontend chat UI.

## ChatPanel

`silo-frontend/src/components/ChatPanel.jsx` is the chat view. It receives `userName`, `userRole`, `conversationId`, `onConversationUpdated`, `messages`, `setMessages`, `selectedChunkId`, and `onSelectCitation`.

### Composer

- Textarea with placeholder "Ask about systems, APIs, or runbooks...".
- Enter sends; Shift+Enter inserts a newline.
- Send button disabled while loading or when the question is empty; shows "Streaming..." during a stream.
- Helper text: "Scoped to your <role> documentation · Enter to send, Shift+Enter for new line".
- Global keyboard handling: when no input is focused and no citation is selected, typing a character focuses the textarea and appends the character to the question.

### Submit Flow (`submitQuestion`)

1. Builds history from non-streaming, non-error messages with text, sliced to the last 6, mapped to `{ role, content }`.
2. Creates an `AbortController`.
3. Optimistically adds a user message and an assistant message (`streaming: true`, `error: false`).
4. Calls `streamChat(trimmed, { conversationId, history, signal, onToken, onDone, onError })`.
5. `onToken` appends text to the assistant message.
6. `onDone` applies `payload.answer`, `payload.citations`, `payload.insufficientContext`, `payload.status`, sets `streaming: false`; if `payload.conversationId`, calls `onConversationUpdated`.
7. `onError` sets `error: true`, `status: "INSUFFICIENT_INFORMATION"`, text from the error message.
8. `finally` clears the abort controller reference and sets `loading: false`.

### Greeting

When `messages.length === 0`, shows "Hey <name>! What are you working on today?" with a subtitle about asking about engineering documentation.

### Message Rendering

- User messages: `user-bubble` on the right.
- Assistant messages: `assistant-entry` with:
  - Status meta: "Access restricted" (danger pill) if `status === "ACCESS_RESTRICTED"`; "Insufficient documentation" (warning pill) if `insufficientContext && !streaming`.
  - Thinking indicator while streaming with no text.
  - `markdown-body` rendering via `react-markdown` + `remark-gfm`; links open in a new tab; tables wrapped in `markdown-table-wrap`.
  - Citations row: `citation-chip` buttons per citation (`chip-file`, optional `chip-section`), clickable to inspect via `onSelectCitation`.

### Citation Chips

Each chip shows `fileName` and optional `sectionTitle`. Clicking calls `onSelectCitation(c)`, which opens `CitationDrawer`.

### Abort

The cleanup effect aborts the controller on unmount.

## CitationDrawer

`silo-frontend/src/components/CitationDrawer.jsx`:
- Dialog triggered by a citation with a `chunkId`.
- Calls `api.get("/api/docs/chunks/" + chunkId)`.
- Shows "Loading chunk from PostgreSQL...", then `chunk.content` in a monospace block with metadata: Role, sectionTitle, chunk index, and `chunkId` footer.
- Escape key closes.

## SSE Streaming

`silo-frontend/src/api/client.js` `streamChat`:
- Native `fetch` to `POST /api/chat/stream` with `Authorization: Bearer <token>`.
- Body: `{ question, history, conversationId? }`.
- Manual SSE frame parsing: splits on `\n\n`, reads `event:` and `data:` lines, parses JSON data.
- `onToken` → `payload.text`; `onDone` → `payload`; `onError` → `payload.message`.
- Throws "Stream ended unexpectedly." if no terminal event.
- 401 → `triggerUnauthorized()`.
- AbortController `signal` supported.

## Conversation Management

- `App` holds `conversations` (list) and `activeConversationId`.
- `loadConversations()` calls `fetchConversations()` when authenticated and not in password-change mode.
- `handleSelectConversation(id)` fetches detail, maps messages to UI shape, sets active conversation.
- `handleNewChat()` clears active conversation and messages.
- New conversations are created server-side on the first chat turn (`resolveOrCreateConversation`); the returned `conversationId` is fed back via `onConversationUpdated`.

## Related Documents

- [chat-api.md](../03-backend/chat-api.md) — Backend chat endpoints.
- [retrieval-and-generation-flow.md](../02-architecture/retrieval-and-generation-flow.md) — RAG flow.
- [citation-and-source-integrity.md](../02-architecture/citation-and-source-integrity.md) — Citation trust model.
- [conversation-architecture.md](../02-architecture/conversation-architecture.md) — Conversation persistence.
- [frontend-api-integration.md](./frontend-api-integration.md) — API client.
- [frontend-error-handling.md](./frontend-error-handling.md) — Error handling.
- [streaming-troubleshooting.md](../10-operations/streaming-troubleshooting.md) — Streaming troubleshooting.

## Source Paths

- `silo-frontend/src/components/ChatPanel.jsx`
- `silo-frontend/src/components/CitationDrawer.jsx`
- `silo-frontend/src/api/client.js` (`streamChat`)
- `silo-frontend/src/App.jsx` (conversation state)
- `silo-frontend/src/styles.css` (chat styles)

---
*End of document. Classification: FRONTEND — frontend chat UI.*