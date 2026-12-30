---
title: "Data Retention and Deletion"
document_id: "NERO-05-005"
access_role: "BACKEND"
tenant_id: "nero"
---

# Data Retention and Deletion

## Purpose and Audience

This document describes how Silo handles data retention and deletion: document deletion, user deletion, conversation deletion, and what is (and is not) automatically purged.

**Audience:** Backend engineers, DevOps engineers, and administrators.

**Access role:** BACKEND. Data lifecycle operations.

## Document Deletion

`DELETE /api/docs/{documentId}` (ADMIN only) → `DocumentService.deleteDocument`:
1. Loads the `DocumentRecord` (404 if missing).
2. Deletes vector chunks via `vectorStore.delete(filter documentId=...)`.
3. Deletes the `DocumentRecord`.
4. Returns HTTP 204.

The document's chunks are removed from `vector_store`; the record is removed from `documents`. There is no soft-delete or archive; deletion is immediate and permanent.

Re-uploading the same `fileName` triggers replacement (old vectors + record deleted, new ones written), not versioning.

## User Deletion

`DELETE /api/admin/users/{userId}` (ADMIN only) → `AdminUserService.deleteUser`:
1. Acquires `pg_advisory_xact_lock(918273646)`.
2. Rejects self-deletion and deletion of the last active administrator.
3. `documentRepository.clearUploadedBy(userId)` → sets `documents.uploaded_by = NULL` for the user's documents (documents remain, but lose their uploader reference).
4. `conversationRepository.clearUser(userId)` → sets `conversations.user_id = NULL` for the user's conversations (conversations remain, orphaned).
5. Deletes the `User` row.

Documents and conversations are **not** cascade-deleted when a user is deleted. The database foreign keys use ON DELETE SET NULL (migration V4), and the application explicitly nulls the references.

## Conversation Deletion

There is no user-facing endpoint to delete a single conversation. Conversations are removed only indirectly:
- When the owning user is deleted, `conversations.user_id` is set NULL (conversation becomes orphaned).
- JPA cascade: `Conversation.messages` uses `cascade = CascadeType.ALL, orphanRemoval = true`, so deleting a `Conversation` entity deletes its messages (but no exposed endpoint deletes conversations directly).

## Role Deletion

`DELETE /api/admin/roles/{roleId}` (ADMIN only):
- Blocked (`ensureRoleSafeToDeactivateOrDelete`) if:
  - It is the last active admin role.
  - Users are assigned to it.
  - Documents are assigned to it (`default_role_id`).
  - Hierarchy edges reference it.
- Edges must be removed first; roles must not be referenced.

## Retention Policy

Silo has no automated retention policy or scheduled purge:
- Documents persist until explicitly deleted by an admin.
- Conversations persist until their owning user is deleted (orphaned) or the database is manually modified.
- There is no TTL on conversations or messages beyond the temporary-password TTL (48 hours) which applies to credentials, not content.
- Vector chunks persist as long as their document record exists.

## What Is Not Deleted Automatically

| Data | Retention | Notes |
|---|---|---|
| Documents | Indefinite | Deleted only via `DELETE /api/docs/{id}` |
| Document chunks | Indefinite | Deleted with the document |
| Users | Indefinite | Deactivated (not deleted) is the normal offboarding path |
| Conversations | Indefinite | Orphaned (user_id NULL) when user deleted |
| Conversation messages | Indefinite | Cascade-deleted only with conversation |
| Temporary passwords | 48 hours | `temp_password_expires_at`; expires, not auto-deleted |
| JWTs | 24 hours (default) | Expire naturally; invalidated on tokenVersion change |

## Safe Deletion Practices

- Never run `DELETE` on `users`, `roles`, or `documents` directly in the database as a routine operation; use the admin API endpoints, which enforce safety checks (last admin, active dependencies).
- `spring.flyway.clean-disabled=true` prevents schema-destroying `flyway clean`.
- `spring.jpa.hibernate.ddl-auto=validate` prevents schema drift.

## Related Documents

- [database-schema.md](./database-schema.md) — Table definitions.
- [entity-relationships.md](./entity-relationships.md) — Foreign keys and deletion behavior.
- [document-api.md](../03-backend/document-api.md) — Document deletion endpoint.
- [admin-user-api.md](../03-backend/admin-user-api.md) — User deletion endpoint.
- [admin-role-api.md](../03-backend/admin-role-api.md) — Role deletion safety checks.
- [database-maintenance.md](./database-maintenance.md) — Operations.
- [database-troubleshooting.md](../10-operations/database-troubleshooting.md) — Troubleshooting (non-destructive).

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java` (`deleteDocument`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AdminUserService.java` (`deleteUser`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java` (`ensureRoleSafeToDeactivateOrDelete`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/Conversation.java` (cascade settings)
- `silo-backend/src/main/resources/db/migration/V4__account_lifecycle.sql` (ON DELETE SET NULL)

---
*End of document. Classification: BACKEND — data retention and deletion.*