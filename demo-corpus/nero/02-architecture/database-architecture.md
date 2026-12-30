---
title: "Database Architecture"
document_id: "NERO-02-012"
access_role: "BACKEND"
tenant_id: "nero"
---

# Database Architecture

## Purpose and Audience

This document describes Silo's database design: tables, columns, relationships, indexes, the vector store, and the Flyway migration history. It is the authoritative schema reference, derived from the actual Flyway migrations and JPA entity definitions.

**Audience:** Backend engineers and DevOps engineers operating PostgreSQL.

**Access role:** BACKEND. Database schema detail.

**Note:** For migration-by-migration history, see [migration-history.md](../05-database/migration-history.md). For entity relationships and deletion behavior, see [entity-relationships.md](../05-database/entity-relationships.md).

## Database Overview

- **Engine:** PostgreSQL 16.
- **Extension:** `pgvector` (provides `vector` type and vector operators/indexes).
- **Hosting:** Docker Compose (`pgvector/pgvector:pg16`) for local development; connection details externalized to `.env`.
- **Schema management:** Flyway migrations V1–V5; `spring.flyway.clean-disabled=true`; `spring.jpa.hibernate.ddl-auto=validate`.
- **Connection:** `spring.datasource.url` from `SPRING_DATASOURCE_URL`, credentials from `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD`.

## Schema Diagram

```mermaid
erDiagram
    users ||--o{ documents : "uploads (uploaded_by, ON DELETE SET NULL)"
    users ||--o{ conversations : "owns (user_id, ON DELETE SET NULL)"
    roles ||--o{ users : "assigns (role_id)"
    roles ||--o{ documents : "defaults to (default_role_id)"
    role_hierarchy }o--|| roles : "parent (parent_role_id)"
    role_hierarchy }o--|| roles : "child (child_role_id)"
    conversations ||--o{ conversation_messages : "contains (conversation_id)"
    vector_store }o--o{ documents : "chunks belong to (documentId metadata, no FK)"
```

## Tables

### `users`

| Column | Type | Constraints | Source |
|---|---|---|---|
| `id` | bigint | PK, identity | V1 |
| `email` | varchar(255) | NOT NULL, UNIQUE | V1 |
| `name` | varchar(100) | nullable | V1 |
| `password` | varchar(255) | NOT NULL (BCrypt hash) | V1 |
| `role_id` | bigint | NOT NULL, FK → roles(id) | V3 (replaced `role` column) |
| `token_version` | integer | NOT NULL DEFAULT 0 | V1/V2 |
| `active` | boolean | NOT NULL DEFAULT true | V4 |
| `created_at` | timestamp(6) tz | NOT NULL DEFAULT now() | V4 |
| `updated_at` | timestamp(6) tz | NOT NULL DEFAULT now() | V4 |
| `must_change_password` | boolean | NOT NULL DEFAULT false | V5 |
| `temp_password_expires_at` | timestamp(6) tz | nullable | V5 |

Indexes: `idx_users_role_id` (V3), `idx_users_active` (V4).

### `roles`

| Column | Type | Constraints | Source |
|---|---|---|---|
| `id` | bigint | PK, identity | V3 |
| `name` | varchar(64) | NOT NULL, UNIQUE | V3 |
| `display_name` | varchar(100) | NOT NULL | V3 |
| `active` | boolean | NOT NULL DEFAULT true | V3 |
| `is_admin` | boolean | NOT NULL DEFAULT false | V3 |
| `created_at` | timestamp(6) tz | NOT NULL DEFAULT now() | V3 |
| `updated_at` | timestamp(6) tz | NOT NULL DEFAULT now() | V3 |

### `role_hierarchy`

| Column | Type | Constraints | Source |
|---|---|---|---|
| `parent_role_id` | bigint | PK part 1, FK → roles(id) | V3 |
| `child_role_id` | bigint | PK part 2, FK → roles(id) | V3 |

Check: `parent_role_id <> child_role_id`. Index: `idx_role_hierarchy_child` (child_role_id).

### `documents`

| Column | Type | Constraints | Source |
|---|---|---|---|
| `id` | uuid | PK | V1 |
| `file_name` | varchar(255) | NOT NULL | V1 |
| `content_hash` | varchar(64) | UNIQUE | V1 |
| `created_at` | timestamp(6) tz | NOT NULL | V1 |
| `default_role_id` | bigint | NOT NULL, FK → roles(id) | V3 (replaced `default_role` column) |
| `uploaded_by` | bigint | nullable, FK → users(id) ON DELETE SET NULL | V1 → V4 (nullable + ON DELETE SET NULL) |
| `chunk_count` | integer | NOT NULL | V1 |

Indexes: `idx_documents_default_role_id` (V3).

### `conversations`

| Column | Type | Constraints | Source |
|---|---|---|---|
| `id` | uuid | PK | V1 |
| `user_id` | bigint | nullable, FK → users(id) ON DELETE SET NULL | V1 → V4 |
| `title` | varchar(120) | NOT NULL | V1 |
| `created_at` | timestamp(6) tz | NOT NULL | V1 |
| `updated_at` | timestamp(6) tz | NOT NULL | V1 |

### `conversation_messages`

| Column | Type | Constraints | Source |
|---|---|---|---|
| `id` | uuid | PK | V1 |
| `conversation_id` | uuid | NOT NULL, FK → conversations(id) | V1 |
| `role` | varchar(20) | NOT NULL, CHECK USER/ASSISTANT | V1 |
| `content` | text | NOT NULL | V1 |
| `citations_json` | text | nullable | V1 |
| `insufficient_context` | boolean | NOT NULL | V1 |
| `status` | varchar(32) | CHECK ANSWERED/INSUFFICIENT_INFORMATION/ACCESS_RESTRICTED | V1 |
| `sequence_number` | integer | NOT NULL | V1 |
| `created_at` | timestamp(6) tz | NOT NULL | V1 |

### `vector_store`

| Column | Type | Constraints | Source |
|---|---|---|---|
| `id` | uuid | PK, DEFAULT `uuid_generate_v4()` | V1 |
| `content` | text | nullable | V1 |
| `metadata` | json | nullable | V1 |
| `embedding` | vector(768) | nullable | V1 |

Index: `spring_ai_vector_index` — HNSW on `embedding` with `vector_cosine_ops`.

### Migration Note on `vector` extension

`CREATE EXTENSION IF NOT EXISTS vector` and `CREATE EXTENSION IF NOT EXISTS "uuid-ossp"` are executed in V1. `uuid_generate_v4()` is used as the default for `vector_store.id`.

## Vector Store Design

The `vector_store` table is managed by Spring AI's `pgvector` integration:
- `spring.ai.vectorstore.pgvector.initialize-schema=false` — the table is created by Flyway (V1), not by Spring AI.
- Embedding dimensions: 768 (`VECTOR_DIMENSIONS`, default 768).
- Distance: cosine (`COSINE_DISTANCE`).
- Index: HNSW (`spring_ai_vector_index` on `embedding vector_cosine_ops`).
- Chunks are written by `VectorStore.add(documents)` and deleted by `vectorStore.delete(filterExpression)`.

Metadata stored as JSON includes `documentId`, `fileName`, `sectionTitle`, `role`, `chunkIndex`, and optionally `externalDocumentId`, `title`, `tenantId`.

## Entity-to-Table Mapping

| Entity | Table | Key annotations |
|---|---|---|
| `User` | `users` | `@Table(name="users")`, `@JoinColumn(name="role_id")` |
| `RoleEntity` | `roles` | `@Table(name="roles")` |
| `RoleHierarchyEdge` | `role_hierarchy` | EmbeddedId `RoleHierarchyEdgeId` |
| `DocumentRecord` | `documents` | `@GeneratedValue(strategy = GenerationType.UUID)` |
| `Conversation` | `conversations` | `@GeneratedValue(strategy = GenerationType.UUID)` |
| `ConversationMessage` | `conversation_messages` | `@Enumerated(EnumType.STRING)` for role/status |

Hibernate `ddl-auto=validate` means the application fails to start if entity mappings drift from the migrated schema.

## Deletion Behavior Summary

| Relationship | On delete of referenced row |
|---|---|
| `documents.uploaded_by` → `users` | ON DELETE SET NULL (V4) |
| `conversations.user_id` → `users` | ON DELETE SET NULL (V4) |
| `conversation_messages.conversation_id` → `conversations` | FK only; JPA cascade ALL + orphan removal on `Conversation.messages` |
| `role_hierarchy` edges → `roles` | FK; application prevents deletion while edges reference the role |
| `documents.default_role_id` → `roles` | FK; application prevents deletion while documents reference the role |
| `users.role_id` → `roles` | FK; application prevents deletion while users reference the role |

## Related Documents

- [migration-history.md](../05-database/migration-history.md) — Chronological migration history.
- [entity-relationships.md](../05-database/entity-relationships.md) — Relationships and deletion behavior.
- [vector-store-design.md](../05-database/vector-store-design.md) — Vector store detail.
- [data-retention-and-deletion.md](../05-database/data-retention-and-deletion.md) — Retention policy.
- [database-maintenance.md](../05-database/database-maintenance.md) — Operations.
- [database-troubleshooting.md](../10-operations/database-troubleshooting.md) — Troubleshooting.
- [docker-and-postgresql.md](../07-infrastructure/docker-and-postgresql.md) — Local database setup.

## Source Paths

- `silo-backend/src/main/resources/db/migration/V1__baseline.sql`
- `silo-backend/src/main/resources/db/migration/V2__sync_baseline_schema.sql`
- `silo-backend/src/main/resources/db/migration/V3__dynamic_roles_and_hierarchy.sql`
- `silo-backend/src/main/resources/db/migration/V4__account_lifecycle.sql`
- `silo-backend/src/main/resources/db/migration/V5__temporary_passwords.sql`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/User.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleEntity.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleHierarchyEdge.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/DocumentRecord.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/Conversation.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/ConversationMessage.java`
- `silo-backend/src/main/resources/application.properties`

---
*End of document. Classification: BACKEND — database schema.*