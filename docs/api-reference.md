[← Back to Silo README](../README.md)

# API Reference

All endpoints except `POST /api/auth/login` and `GET /actuator/health` require a `Bearer <jwt>` token in the `Authorization` header.

## Authentication (`/api/auth`)

| Method | Path | Access | Request Body | Response |
|---|---|---|---|---|
| `POST` | `/api/auth/login` | Public | `{ "email", "password" }` | `AuthResponse` |
| `POST` | `/api/auth/change-password` | Authenticated (including restricted sessions) | `{ "currentPassword", "newPassword" }` | `204 No Content` |

**Login Example:**

```http
POST /api/auth/login
Content-Type: application/json

{
  "email": "backend@nero.dev",
  "password": "<password>"
}
```

```json
{
  "token": "<jwt>",
  "name": "Backend Engineer",
  "email": "backend@nero.dev",
  "role": "BACKEND",
  "mustChangePassword": false
}
```

## Chat (`/api/chat`)

| Method | Path | Access | Request Body | Response |
|---|---|---|---|---|
| `POST` | `/api/chat` | Authenticated (non-restricted) | `ChatRequest` | `ChatResponse` |
| `POST` | `/api/chat/stream` | Authenticated (non-restricted) | `ChatRequest` | `text/event-stream` (`token`, `done`, `error`) |

**Chat Request & Response Example:**

```json
{
  "question": "How does Silo filter documents during RAG retrieval?",
  "history": [
    { "role": "user", "content": "Tell me about Silo's RAG pipeline." }
  ],
  "conversationId": null
}
```

```json
{
  "status": "ANSWERED",
  "answer": "Silo computes the caller's role closure and filters vector_store in pgvector before LLM context construction.",
  "citations": [
    {
      "chunkId": "11111111-1111-1111-1111-111111111111",
      "fileName": "rag-architecture.md",
      "sectionTitle": "Retrieval-Time Filtering",
      "snippet": "..."
    }
  ],
  "insufficientContext": false,
  "conversationId": "22222222-2222-2222-2222-222222222222"
}
```

**SSE Stream Events (`POST /api/chat/stream`):**

```text
event: token
data: {"text":"Silo computes "}

event: done
data: {"status":"ANSWERED","answer":"...","citations":[...],"insufficientContext":false,"conversationId":"..."}
```

## Conversations (`/api/conversations`)

| Method | Path | Access | Description & Response |
|---|---|---|---|
| `GET` | `/api/conversations` | Authenticated (non-restricted) | Lists caller's conversations: `[{ id, title, isImmutable, createdAt, updatedAt }]` |
| `GET` | `/api/conversations/{id}` | Authenticated (owner only) | Returns `ConversationDetailResponse`: `{ id, title, isImmutable, createdAt, updatedAt, messages }` |

## Documents (`/api/docs`)

| Method | Path | Access | Description & Response |
|---|---|---|---|
| `POST` | `/api/docs/upload` | `ROLE_ADMIN` | Multipart Markdown upload (`file`, optional `role`); returns `DocumentSummaryResponse`: `{ id, fileName, defaultRole, chunkCount, isImmutable, createdAt }` |
| `GET` | `/api/docs` | Authenticated (non-restricted) | Lists documents accessible under caller's DAG closure: `[DocumentSummaryResponse]` |
| `GET` | `/api/docs/chunks/{chunkId}` | Authenticated (non-restricted) | Returns `ChunkDetailResponse`: `{ chunkId, documentId, fileName, sectionTitle, role, chunkIndex, content }` if role is accessible |
| `DELETE` | `/api/docs/{documentId}` | `ROLE_ADMIN` | Deletes mutable document and its `vector_store` chunks (`403` if `isImmutable = true`) |

## Administration — Users (`/api/admin/users`)

All endpoints require `ROLE_ADMIN`. `AdminUserResponse` fields: `{ id, name, email, role, isAdmin, active, mustChangePassword, tempPasswordExpiresAt, isImmutable, createdAt, updatedAt }`.

| Method | Path | Request / Notes | Response |
|---|---|---|---|
| `GET` | `/api/admin/users` | Lists all accounts | `[AdminUserResponse]` |
| `GET` | `/api/admin/users/{userId}` | Fetches one account | `AdminUserResponse` |
| `POST` | `/api/admin/users` | `{ name, email, role }` | `AdminUserCredentialResponse`: `{ user, temporaryPassword }` |
| `POST` | `/api/admin/users/{userId}/reset-password` | Generates 16-char temp password, `tokenVersion++` (`400` self-reset, `403` immutable) | `AdminUserCredentialResponse`: `{ user, temporaryPassword }` |
| `PATCH` | `/api/admin/users/{userId}/role` | `{ role }` (`tokenVersion++`, `403` immutable) | `AdminUserResponse` |
| `PATCH` | `/api/admin/users/{userId}/status` | `{ active }` (`tokenVersion++` on deactivation, `403` immutable) | `AdminUserResponse` |
| `DELETE` | `/api/admin/users/{userId}` | Deletes mutable user; preserves documents/conversations (`403` immutable) | `204 No Content` |

## Administration — Roles and Hierarchy (`/api/admin/roles`)

All endpoints require `ROLE_ADMIN`. `RoleResponse` fields: `{ id, name, displayName, active, isAdmin, isImmutable, createdAt, updatedAt }`.

| Method | Path | Request / Notes | Response |
|---|---|---|---|
| `GET` | `/api/admin/roles` | Lists all roles | `[RoleResponse]` |
| `POST` | `/api/admin/roles` | `{ name, displayName, isAdmin }` | `RoleResponse` |
| `PATCH` | `/api/admin/roles/{roleId}` | `{ displayName?, active? }` (`403` immutable) | `RoleResponse` |
| `DELETE` | `/api/admin/roles/{roleId}` | Deletes unused mutable role (`403` immutable) | `204 No Content` |
| `GET` | `/api/admin/roles/edges` | Lists all `parent -> child` DAG edges | `[RoleEdgeResponse]` |
| `POST` | `/api/admin/roles/edges` | `{ parentRoleId, childRoleId }` (advisory-locked cycle check) | `RoleEdgeResponse` |
| `DELETE` | `/api/admin/roles/edges` | `{ parentRoleId, childRoleId }` (`403` immutable) | `204 No Content` |

## Health

| Method | Path | Access | Response |
|---|---|---|---|
| `GET` | `/actuator/health` | Public | `{"status":"UP"}` (`show-details=never`) |
