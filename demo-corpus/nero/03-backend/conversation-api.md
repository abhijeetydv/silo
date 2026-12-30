---
title: "Conversation API"
document_id: "NERO-03-006"
access_role: "BACKEND"
tenant_id: "nero"
---

# Conversation API

## Purpose and Audience

This document details the conversation endpoints: listing and retrieving conversations. It covers request/response structures, authorization (owner isolation), and failure scenarios.

**Audience:** Backend engineers and frontend engineers integrating conversation history.

**Access role:** BACKEND. Conversation persistence API.

## Endpoints

| Endpoint | Method | Auth | Controller |
|---|---|---|---|
| `/api/conversations` | GET | Authenticated | `ConversationController` |
| `/api/conversations/{id}` | GET | Authenticated (owner) | `ConversationController` |

## GET /api/conversations

### Response

List of `ConversationSummaryResponse`:

| Field | Type | Description |
|---|---|---|
| `id` | UUID | Conversation ID |
| `title` | String | Conversation title |
| `createdAt` | Instant | Creation time |
| `updatedAt` | Instant | Last update time |

### Behavior

`ConversationService.listForUser(userEmail)`:
- Loads the user (HTTP 401 "User not found" if absent).
- Returns `conversationRepository.findByUserIdOrderByUpdatedAtDesc(user.getId())` mapped to summaries.
- Owner-isolated: only the authenticated user's conversations are listed.

## GET /api/conversations/{id}

### Response

`ConversationDetailResponse`:

| Field | Type | Description |
|---|---|---|
| `id` | UUID | Conversation ID |
| `title` | String | Conversation title |
| `createdAt` | Instant | Creation time |
| `updatedAt` | Instant | Last update time |
| `messages` | List<`PersistedMessageResponse`> | Messages, oldest first |

`PersistedMessageResponse`:

| Field | Type | Description |
|---|---|---|
| `id` | UUID | Message ID |
| `role` | String | `"user"` or `"assistant"` |
| `content` | String | Message text |
| `citations` | List<`Citation`> | Stored citations (snippet omitted) |
| `insufficientContext` | boolean | Whether the turn was insufficient |
| `status` | `ResponseStatus` | Turn outcome |
| `createdAt` | Instant | Message time |

### Authorization

`ConversationService.getForUser(conversationId, userEmail)`:
- Loads the user (HTTP 401 if absent).
- `conversationRepository.findByIdAndUserId(conversationId, user.getId())` → HTTP 404 "Conversation not found" if missing or owned by another user.
- Owner-isolated: a caller cannot retrieve another user's conversation, regardless of role.

### Failure Scenarios

| HTTP status | Message | Cause |
|---|---|---|
| 401 | User not authenticated | No email |
| 401 | User not found | Email not in database |
| 404 | Conversation not found | Wrong ID or not owned by caller |

## Conversation Creation

Conversations are created implicitly by `ChatService.ask` / `streamAsk` via `ConversationService.resolveOrCreateConversation(conversationId, callerEmail, question)`:
- If `conversationId` is provided and owned by the caller, reuse it.
- Otherwise, create a new conversation titled from the question (`buildTitle`, max 60 chars).
- Each turn persists a USER message and an ASSISTANT message via `saveTurn`.

## Message Persistence

`ConversationService.saveTurn`:
- `nextSeq = conversation.getMessages().size()`.
- USER message: content = user question, `insufficientContext = false`, `sequenceNumber = nextSeq`.
- ASSISTANT message: content = answer, `citationsJson` serialized (chunkId, fileName, sectionTitle only), `insufficientContext`, `status`, `sequenceNumber = nextSeq + 1`.
- `conversation.setUpdatedAt(now)`; save and flush.

## Deletion Behavior

When a user is deleted (`AdminUserService.deleteUser`):
- `conversationRepository.clearUser(userId)` sets `conversations.user_id = NULL` for the user's conversations.
- Conversations are not cascade-deleted at the SQL level; they become orphaned (user_id NULL) and are unreachable via `getForUser`.
- `FK` constraint `fk_conversations_user` uses ON DELETE SET NULL (migration V4).

## Frontend Integration

`silo-frontend/src/App.jsx`:
- `fetchConversations()` loads the list on auth.
- `fetchConversation(id)` loads detail and populates `messages`.
- Messages are mapped from `PersistedMessageResponse`: `sender` from `role`, `citations`, `insufficientContext`, `status`.

`silo-frontend/src/api/client.js`:
- `fetchConversations()` → `GET /api/conversations`.
- `fetchConversation(id)` → `GET /api/conversations/${id}`.

## Related Documents

- [conversation-architecture.md](../02-architecture/conversation-architecture.md) — Conversation persistence design.
- [chat-api.md](./chat-api.md) — Chat endpoints that create conversations.
- [database-schema.md](../05-database/database-schema.md) — `conversations` and `conversation_messages` tables.
- [entity-relationships.md](../05-database/entity-relationships.md) — Foreign keys and deletion.
- [api-reference.md](./api-reference.md) — Consolidated endpoint list.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/ConversationController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ConversationService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/repository/ConversationRepository.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/Conversation.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/ConversationMessage.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/ConversationSummaryResponse.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/ConversationDetailResponse.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/PersistedMessageResponse.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/ResponseStatus.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AdminUserService.java` (deleteUser → clearUser)
- `silo-frontend/src/api/client.js`
- `silo-frontend/src/App.jsx`

---
*End of document. Classification: BACKEND — conversation API.*