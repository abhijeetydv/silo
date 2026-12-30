---
title: "Entity Relationships"
document_id: "NERO-05-002"
access_role: "BACKEND"
tenant_id: "nero"
---

# Entity Relationships

## Purpose and Audience

This document describes the relationships among Silo's database tables: foreign keys, deletion behavior, cardinality, and the role hierarchy graph.

**Audience:** Backend and DevOps engineers.

**Access role:** BACKEND. Database relationships.

## Relationship Diagram

```mermaid
erDiagram
    users ||--o{ documents : "uploads"
    users ||--o{ conversations : "owns"
    roles ||--o{ users : "assigns"
    roles ||--o{ documents : "defaults to"
    role_hierarchy }o--|| roles : "parent"
    role_hierarchy }o--|| roles : "child"
    conversations ||--o{ conversation_messages : "contains"
    vector_store }o--o{ documents : "chunks (metadata documentId, no FK)"
```

## Foreign Keys

| FK | Column | References | On delete | Defined in |
|---|---|---|---|---|
| `fk_users_role` | `users.role_id` | `roles(id)` | (none) | V3 |
| `fk_role_hierarchy_parent` | `role_hierarchy.parent_role_id` | `roles(id)` | (none) | V3 |
| `fk_role_hierarchy_child` | `role_hierarchy.child_role_id` | `roles(id)` | (none) | V3 |
| `fk_documents_default_role` | `documents.default_role_id` | `roles(id)` | (none) | V3 |
| `fk_documents_uploaded_by` | `documents.uploaded_by` | `users(id)` | SET NULL | V1 → V4 |
| `fk_conversations_user` | `conversations.user_id` | `users(id)` | SET NULL | V1 → V4 |
| `fkcr8qqgnqnaqq2hw3gr4wtfe2a` | `conversation_messages.conversation_id` | `conversations(id)` | (none) | V1 → V2 |

## Deletion Behavior

| Deleted row | Effect on referencing rows |
|---|---|
| `users` | `documents.uploaded_by` → NULL; `conversations.user_id` → NULL. Referencing rows are preserved (orphaned), not cascade-deleted. Application code (`AdminUserService.deleteUser`) explicitly nulls these before deleting the user. |
| `roles` | Blocked at the application level if users, documents, or hierarchy edges reference the role (`ensureRoleSafeToDeactivateOrDelete`). No database ON DELETE CASCADE. |
| `conversations` | `conversation_messages` are cascade-deleted via JPA (`cascade = CascadeType.ALL, orphanRemoval = true` on `Conversation.messages`). |

## Cardinality

- `users` → `roles`: many-to-one (each user has exactly one role).
- `roles` → `users`: one-to-many.
- `users` → `documents`: one-to-many (a document has one optional uploader).
- `roles` → `documents`: one-to-many (a document has one default role).
- `roles` ↔ `roles` (via `role_hierarchy`): many-to-many through the edge table; represents the DAG.
- `conversations` → `users`: many-to-one (optional).
- `conversations` → `conversation_messages`: one-to-many (cascade delete).
- `documents` ↔ `vector_store`: one-to-many logically via `metadata.documentId` (no FK; chunks carry `documentId` in JSON metadata).

## Role Hierarchy Graph

The `role_hierarchy` table implements a directed acyclic graph:
- Edge `parent_role_id → child_role_id`.
- Constraint `chk_role_hierarchy_no_self_loop`: no self-loops.
- Application-level cycle prevention (`RoleHierarchyService.isReachable`) before inserting edges.
- Application-level rule: non-admin roles cannot inherit from admin roles.
- Access computation: BFS from a role through child edges; transitive closure; cached in `closureCache`.

## JPA Mapping Notes

| Entity | Table | Key mapping |
|---|---|---|
| `User` | `users` | `@ManyToOne` to `RoleEntity` via `role_id`, EAGER fetch |
| `RoleEntity` | `roles` | — |
| `RoleHierarchyEdge` | `role_hierarchy` | EmbeddedId `RoleHierarchyEdgeId(parentRoleId, childRoleId)` |
| `DocumentRecord` | `documents` | `@ManyToOne` to `RoleEntity` (`default_role_id`, EAGER); `@ManyToOne` to `User` (`uploaded_by`, LAZY, optional) |
| `Conversation` | `conversations` | `@ManyToOne` to `User` (`user_id`, LAZY, optional); `@OneToMany` cascade ALL, orphan removal |
| `ConversationMessage` | `conversation_messages` | `@ManyToOne` to `Conversation`; `@Enumerated(EnumType.STRING)` for role/status |

## Related Documents

- [database-schema.md](./database-schema.md) — Table definitions.
- [migration-history.md](./migration-history.md) — Migration chronology.
- [database-architecture.md](../02-architecture/database-architecture.md) — Database architecture.
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) — Role DAG semantics.
- [data-retention-and-deletion.md](./data-retention-and-deletion.md) — Retention and deletion policy.

## Source Paths

- `silo-backend/src/main/resources/db/migration/V1__baseline.sql` through `V5__temporary_passwords.sql`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/` (all entities)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java` (`ensureRoleSafeToDeactivateOrDelete`, `isReachable`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AdminUserService.java` (`deleteUser`)

---
*End of document. Classification: BACKEND — entity relationships.*