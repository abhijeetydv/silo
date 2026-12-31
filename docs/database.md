[← Back to Silo README](../README.md)

# Database Design

Silo uses PostgreSQL 16 with the `pgvector` and `uuid-ossp` extensions to store relational domain data and `768`-dimensional vector embeddings in a single database.

## Entity Relationship Diagram

```mermaid
erDiagram
    roles ||--o{ role_hierarchy : "parent_role_id / child_role_id"
    roles ||--o{ users : "role_id"
    roles ||--o{ documents : "default_role_id"
    users ||--o{ documents : "uploaded_by (ON DELETE SET NULL)"
    users ||--o{ conversations : "user_id (ON DELETE SET NULL)"
    conversations ||--o{ conversation_messages : "conversation_id"
    documents ||..o{ vector_store : "metadata.documentId (logical UUID)"

    roles {
        bigint id PK
        varchar name UK
        varchar display_name
        boolean active
        boolean is_admin
        boolean is_immutable
    }
    role_hierarchy {
        bigint parent_role_id PK,FK
        bigint child_role_id PK,FK
        boolean is_immutable
    }
    users {
        bigint id PK
        varchar email UK
        varchar name
        varchar password
        bigint role_id FK
        integer token_version
        boolean active
        boolean must_change_password
        timestamptz temp_password_expires_at
        boolean is_immutable
    }
    documents {
        uuid id PK
        varchar file_name
        varchar content_hash UK
        integer chunk_count
        bigint default_role_id FK
        bigint uploaded_by FK
        boolean is_immutable
    }
    conversations {
        uuid id PK
        bigint user_id FK
        varchar title
        boolean is_immutable
    }
    conversation_messages {
        uuid id PK
        uuid conversation_id FK
        varchar role
        text content
        text citations_json
        varchar status
        boolean insufficient_context
        integer sequence_number
    }
    vector_store {
        uuid id PK
        text content
        json metadata
        vector embedding
    }
```

## Flyway Migrations (`V1`–`V6`)

All schema changes are managed by Flyway (`silo-backend/src/main/resources/db/migration/`) with Hibernate set to `spring.jpa.hibernate.ddl-auto=validate`:

| Migration | Summary |
|---|---|
| `V1__baseline.sql` | Enables `uuid-ossp` and `vector`; creates `users`, `documents`, `conversations`, `conversation_messages`, `vector_store` (`vector(768)`), and HNSW index `spring_ai_vector_index` (`vector_cosine_ops`). |
| `V2__sync_baseline_schema.sql` | Synchronizes baseline constraints/indexes across pre-Flyway schemas. |
| `V3__dynamic_roles_and_hierarchy.sql` | Adds `roles` and `role_hierarchy` (with `chk_role_hierarchy_no_self_loop`), seeds `INTERN`, `BACKEND`, `ADMIN` and baseline edges, and migrates `users.role` and `documents.default_role` to `role_id` / `default_role_id` foreign keys. |
| `V4__account_lifecycle.sql` | Adds `users.active`, `created_at`, `updated_at`, `idx_users_active`, and changes `documents.uploaded_by` and `conversations.user_id` foreign keys to `ON DELETE SET NULL`. |
| `V5__temporary_passwords.sql` | Adds `users.must_change_password` and `users.temp_password_expires_at`. |
| `V6__protected_showcase_data.sql` | Adds `is_immutable BOOLEAN NOT NULL DEFAULT false` to `users`, `roles`, `role_hierarchy`, `documents`, and `conversations`. |

## Vector Storage and Logical Linkage

`vector_store` uses Spring AI's `PgVectorStore` table layout and an HNSW cosine index from `V1__baseline.sql`:

```sql
CREATE TABLE IF NOT EXISTS vector_store (
    id uuid NOT NULL DEFAULT uuid_generate_v4(),
    content text,
    metadata json,
    embedding vector(768),
    CONSTRAINT vector_store_pkey PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS spring_ai_vector_index
    ON vector_store USING hnsw (embedding vector_cosine_ops);
```

- **Logical Document–Vector Link:** `vector_store` has no SQL foreign key to `documents`; instead, each chunk's `metadata` JSON stores `"documentId": "<uuid>"` and `"role": "<ROLE_NAME>"`. `DocumentService` and `ShowcaseCleanupService` remove document chunks via `metadata->>'documentId'`.
- **User Deletion Integrity:** `documents.uploaded_by` and `conversations.user_id` use `ON DELETE SET NULL`, preserving historical documents and conversations when a mutable user is deleted.
- **Role Hierarchy Integrity:** `role_hierarchy` enforces composite primary key `(parent_role_id, child_role_id)` and `CHECK (parent_role_id <> child_role_id)`, indexed by `idx_role_hierarchy_child`.
