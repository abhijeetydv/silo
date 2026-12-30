---
title: "ADR-005: Persistent Conversations"
document_id: "NERO-11-005"
access_role: "BACKEND"
tenant_id: "nero"
---

# ADR-005: Persistent Conversations

## Status

**Verified.** Conversations and messages are persisted in PostgreSQL and are owner-isolated.

## Context

Silo needs to let users resume past chats and review previous answers with their citations.

## Decision

Conversations (`conversations` table) and messages (`conversation_messages` table) are persisted per user. Each chat turn saves a USER message and an ASSISTANT message (with `citations_json`, `insufficient_context`, `status`, `sequence_number`). Conversations are owner-isolated via `findByIdAndUserId`; a user cannot read another user's conversations. When a user is deleted, `conversations.user_id` is set NULL (ON DELETE SET NULL); conversations are not cascade-deleted.

## Consequences

### Positive
- Conversation history survives across sessions.
- Citations are stored with messages for later review.
- Owner isolation prevents cross-user conversation access.

### Negative
- No user-facing conversation deletion endpoint exists.
- Orphaned conversations (user_id NULL) are not purged automatically.
- No conversation search or sharing.

## Related Documents

- [conversation-architecture.md](../02-architecture/conversation-architecture.md)
- [conversation-api.md](../03-backend/conversation-api.md)
- [database-schema.md](../05-database/database-schema.md)
- [data-retention-and-deletion.md](../05-database/data-retention-and-deletion.md)

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ConversationService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/Conversation.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/ConversationMessage.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/repository/ConversationRepository.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AdminUserService.java` (`deleteUser` → `clearUser`)

---
*End of document. Classification: BACKEND — ADR. Verified against implementation.*