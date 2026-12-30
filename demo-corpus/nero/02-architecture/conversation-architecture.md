---
title: "Conversation Architecture"
document_id: "NERO-02-010"
access_role: "BACKEND"
tenant_id: "nero"
---

# Conversation Architecture

## Purpose and Audience

This document describes how Silo persists conversations and messages: ownership, message structure, streaming persistence, history limits, and authorization.

**Audience:** Backend engineers and support engineers investigating conversation issues.

**Access role:** BACKEND. Conversation persistence implementation.

## Architecture Diagram

```mermaid
flowchart LR
    subgraph API [API layer]
        CNVC[ConversationController<br/>GET /api/conversations<br/>GET /api/conversations/{id}]
        CHC[ChatController<br/>POST /api/chat<br/>POST /api/chat/stream]
    end

    subgraph SVC [Service layer]
        CNS[ConversationService]
        CHS[ChatService]
    end

    subgraph REPO [Repositories]
        CR[ConversationRepository<br/>findByIdAndUserId<br/>findByUserIdOrderByUpdatedAtDesc<br/>clearUser]
        UR[UserRepository]
    end

    subgraph DB [(PostgreSQL)]
        CONVS[(conversations)]
        MSGS[(conversation_messages)]
        USERS[(users)]
    end

    CNVC --> CNS
    CHC --> CNS
    CNS --> CR
    CNS --> UR
    CR --> CONVS
    CR --> MSGS
    UR --> USERS
    CHS --> CNS: saveTurn
```

## Entities

### `Conversation`

| Field | Type | Notes |
|---|---|---|
| `id` | UUID | PK, generated |
| `user` | User (FK) | nullable, ON DELETE SET NULL |
| `title` | varchar(120) | NOT NULL |
| `created_at` | timestamp | NOT NULL, not updatable |
| `updated_at` | timestamp | NOT NULL, auto-updated |
| `messages` | List<ConversationMessage> | cascade ALL, orphan removal, ordered by sequenceNumber, createdAt |

### `ConversationMessage`

| Field | Type | Notes |
|---|---|---|
| `id` | UUID | PK, generated |
| `conversation` | Conversation (FK) | NOT NULL |
| `role` | MessageRole (USER/ASSISTANT) | NOT NULL, enum string |
| `content` | text | NOT NULL |
| `citations_json` | text | nullable, JSON array of `{chunkId, fileName, sectionTitle}` |
| `insufficient_context` | boolean | NOT NULL |
| `status` | ResponseStatus | ANSWERED / INSUFFICIENT_INFORMATION / ACCESS_RESTRICTED |
| `sequence_number` | int | NOT NULL |
| `created_at` | timestamp | NOT NULL |

`ConversationMessage.MessageRole` is a Java enum `USER`, `ASSISTANT`. Persisted as lowercase (`user`/`assistant`) in responses.

## Service: ConversationService

### `listForUser(userEmail)`
- Loads the user (HTTP 401 if not found).
- Returns `conversationRepository.findByUserIdOrderByUpdatedAtDesc(user.getId())` mapped to `ConversationSummaryResponse(id, title, createdAt, updatedAt)`.
- Owner-isolated: a user can only list their own conversations.

### `getForUser(conversationId, userEmail)`
- Loads the user.
- `conversationRepository.findByIdAndUserId(conversationId, user.getId())` → HTTP 404 "Conversation not found" if missing or owned by another user.
- Maps messages to `PersistedMessageResponse(id, role, content, citations, insufficientContext, status, createdAt)`.
- Citations are deserialized from `citations_json`; parse failures yield an empty list.

### `resolveOrCreateConversation(conversationId, userEmail, firstQuestion)`
- Loads the user.
- If `conversationId != null`: verify ownership via `findByIdAndUserId`, return existing ID.
- Else: create `Conversation` with title from `buildTitle(firstQuestion)`, save and flush, return ID.

### `saveTurn(conversationId, userEmail, userContent, assistantResponse)`
- Loads user and verifies conversation ownership.
- `nextSeq = conversation.getMessages().size()`.
- Persists a USER message (content = userContent, insufficientContext = false, sequenceNumber = nextSeq).
- Persists an ASSISTANT message (content = assistant answer, citationsJson serialized, insufficientContext, status, sequenceNumber = nextSeq + 1).
- `conversation.setUpdatedAt(now)`; save and flush.

### `buildTitle(question)`
- Trims and collapses whitespace.
- If ≤ 60 chars, returns as-is.
- Else returns first 57 chars + `...`.

## ChatService Integration

`ChatService.ask` / `streamAsk`:
- Calls `resolveOrCreateConversation` when `ConversationService` is non-null.
- Passes `activeConversationId` into the `ChatResponse`.
- Calls `persistIfEnabled(...)` → `conversationService.saveTurn(...)` after each turn.
- If `conversationService == null` or `conversationId == null`, persistence is skipped (stateless mode).

## Authorization

All conversation access is owner-isolated:
- `findByIdAndUserId` ensures a user can only read their own conversations.
- `listForUser` filters by user ID.
- There is no cross-user conversation access, regardless of role. ADMIN cannot read another user's conversations through the conversation API (though ADMIN can delete a user, which sets `conversations.user_id` to NULL via ON DELETE SET NULL).

## Deletion Behavior

When a user is deleted (`AdminUserService.deleteUser`):
- `conversationRepository.clearUser(userId)` sets `conversations.user_id = NULL` for the user's conversations (ON DELETE SET NULL at the DB level; the JPA modifying query also nulls it).
- Conversations are not cascade-deleted; they become orphaned (user_id NULL) and are no longer reachable via `getForUser` (which requires a matching user).
- `documentRepository.clearUploadedBy(userId)` similarly nulls `documents.uploaded_by`.

## History Limits

Client-supplied history is capped by `ChatService.sanitizeHistory`:
- Max 6 messages.
- Max 1500 characters per message.
- Max 4500 total characters.
- Oldest messages dropped first to meet the total budget.

Persisted messages have no explicit length limit beyond the `text` column type, but the UI sends at most 6 messages.

## Related Documents

- [chat-api.md](../03-backend/chat-api.md) — Chat endpoints that create conversations.
- [conversation-api.md](../03-backend/conversation-api.md) — Conversation endpoints.
- [database-schema.md](../05-database/database-schema.md) — `conversations` and `conversation_messages` tables.
- [entity-relationships.md](../05-database/entity-relationships.md) — Foreign keys and deletion behavior.
- [rag-architecture.md](./rag-architecture.md) — RAG flow that produces messages.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/ConversationController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ConversationService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/Conversation.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/ConversationMessage.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/repository/ConversationRepository.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java` (persistIfEnabled)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AdminUserService.java` (deleteUser → clearUser)
- `silo-frontend/src/App.jsx` (conversation list/detail state)
- `silo-frontend/src/components/ChatPanel.jsx`

---
*End of document. Classification: BACKEND — conversation persistence.*