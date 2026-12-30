---
title: "Silo API Reference"
document_id: "NERO-03-002"
access_role: "BACKEND"
tenant_id: "nero"
---

# Silo API Reference

## Purpose and Audience

This is the consolidated reference for all Silo backend HTTP endpoints. Every endpoint is verified against the controller and DTO source code. No endpoints are invented.

**Audience:** Backend and frontend engineers integrating with Silo.

**Access role:** BACKEND. API implementation detail.

## Base URL and Conventions

- Base URL (development): `http://localhost:8080`.
- Content-Type: `application/json` for JSON endpoints; `multipart/form-data` for document upload.
- Authentication: `Authorization: Bearer <JWT>` on all endpoints except `POST /api/auth/login`.
- Errors: `ResponseStatusException` mapped to HTTP status codes; error body is typically a plain message string or JSON `{"error": "..."}`.

## Endpoint Index

| Area | Endpoint | Method | Auth | Controller |
|---|---|---|---|---|
| Authentication | `/api/auth/login` | POST | None | `AuthController` |
| Authentication | `/api/auth/change-password` | POST | Authenticated (incl. restricted) | `AuthController` |
| Chat | `/api/chat` | POST | Authenticated | `ChatController` |
| Chat (stream) | `/api/chat/stream` | POST | Authenticated | `ChatController` |
| Conversations | `/api/conversations` | GET | Authenticated | `ConversationController` |
| Conversations | `/api/conversations/{id}` | GET | Authenticated (owner) | `ConversationController` |
| Documents | `/api/docs/upload` | POST | ADMIN | `DocumentController` |
| Documents | `/api/docs` | GET | Authenticated | `DocumentController` |
| Documents | `/api/docs/chunks/{chunkId}` | GET | Authenticated (role) | `DocumentController` |
| Documents | `/api/docs/{documentId}` | DELETE | ADMIN | `DocumentController` |
| Admin users | `/api/admin/users` | GET | ADMIN | `AdminUserController` |
| Admin users | `/api/admin/users/{id}` | GET | ADMIN | `AdminUserController` |
| Admin users | `/api/admin/users` | POST | ADMIN | `AdminUserController` |
| Admin users | `/api/admin/users/{id}/reset-password` | POST | ADMIN | `AdminUserController` |
| Admin users | `/api/admin/users/{id}/role` | PATCH | ADMIN | `AdminUserController` |
| Admin users | `/api/admin/users/{id}/status` | PATCH | ADMIN | `AdminUserController` |
| Admin users | `/api/admin/users/{id}` | DELETE | ADMIN | `AdminUserController` |
| Admin roles | `/api/admin/roles` | GET | ADMIN | `AdminRoleController` |
| Admin roles | `/api/admin/roles` | POST | ADMIN | `AdminRoleController` |
| Admin roles | `/api/admin/roles/{id}` | PATCH | ADMIN | `AdminRoleController` |
| Admin roles | `/api/admin/roles/{id}` | DELETE | ADMIN | `AdminRoleController` |
| Admin roles | `/api/admin/roles/edges` | GET | ADMIN | `AdminRoleController` |
| Admin roles | `/api/admin/roles/edges` | POST | ADMIN | `AdminRoleController` |
| Admin roles | `/api/admin/roles/edges` | DELETE | ADMIN | `AdminRoleController` |

## Detailed Endpoint Specifications

### Authentication

#### POST /api/auth/login

| Field | Type | Required | Description |
|---|---|---|---|
| `email` | string (email) | Yes | User email |
| `password` | string | Yes | User password |

Response (`AuthResponse`):
- `token` (string) — HS256 JWT.
- `name` (string) — User display name.
- `email` (string) — User email.
- `role` (string) — Role name.
- `mustChangePassword` (boolean) — Whether a password change is required.

Failure scenarios:
- 401 "Invalid credentials" — user not found or wrong password.
- 403 "User account is deactivated" — `active=false`.
- 403 "Assigned role is inactive" — role inactive.
- 403 "Temporary password has expired..." — `tempPasswordExpiresAt` in the past.

Source: `AuthController.login`, `AuthService.login`.

#### POST /api/auth/change-password

| Field | Type | Required | Description |
|---|---|---|---|
| `currentPassword` | string | Yes | Current password |
| `newPassword` | string (8–100 chars) | Yes | New password |

Failure scenarios:
- 401 — not authenticated / user not found.
- 403 — account deactivated, role inactive, or expired temporary password.
- 400 "Current password is incorrect" — BCrypt mismatch.
- 400 — new password fails `PasswordPolicy`.
- 400 "New password must differ from current password".

On success: increments `tokenVersion`, clears `mustChangePassword` and `tempPasswordExpiresAt`, issues a new JWT.

Source: `AuthController.changePassword`, `AuthService.changePassword`.

### Chat

#### POST /api/chat

| Field | Type | Required | Description |
|---|---|---|---|
| `question` | string | Yes | User question |
| `history` | array of `{role, content}` | No (default []) | Max 6 messages |
| `conversationId` | UUID | No | Existing conversation or null to create |

Response (`ChatResponse`):
- `status` (`ANSWERED`/`INSUFFICIENT_INFORMATION`/`ACCESS_RESTRICTED`)
- `answer` (string)
- `citations` (array of `Citation`)
- `insufficientContext` (boolean)
- `conversationId` (UUID)

Source: `ChatController.chat`, `ChatService.ask`.

#### POST /api/chat/stream

Produces `text/event-stream`. Returns an `SseEmitter`.

Events:
- `token`: `{ "text": "..." }`
- `done`: full `ChatResponse` JSON
- `error`: `{ "message": "..." }`

The LLM response includes a metadata trailer `<<<SILO_META>>>...<<<END_SILO_META>>>` with `insufficientContext` and `citedChunkIds`.

Source: `ChatController.chatStream`, `ChatService.streamAsk`.

### Documents

#### POST /api/docs/upload (ADMIN)

Multipart form:
- `file` (MultipartFile) — must end in `.md`.
- `defaultRole` (string) — required when frontmatter lacks `access_role`.

Response (`DocumentSummaryResponse`): `id`, `fileName`, `defaultRole`, `chunkCount`, `createdAt`. HTTP 201.

Failure scenarios:
- 400 — empty file, non-`.md`, invalid filename, missing `defaultRole`, zero chunks, bad frontmatter.
- 409 — duplicate content (`content_hash` unique violation).
- 403 — caller is not ADMIN.

Source: `DocumentController.upload`, `DocumentService.upload`.

#### GET /api/docs

Response: list of `DocumentSummaryResponse` for documents whose `default_role` is in the caller's accessible role set.

Source: `DocumentController.list`, `DocumentService.listAccessible`.

#### GET /api/docs/chunks/{chunkId}

Response (`ChunkDetailResponse`): `chunkId`, `documentId`, `fileName`, `sectionTitle`, `role`, `chunkIndex`, `content`.

Failure scenarios:
- 404 — chunk not found.
- 403 — caller's role cannot access the chunk's role.

Source: `DocumentController.getChunk`, `DocumentService.getChunkById`.

#### DELETE /api/docs/{documentId} (ADMIN)

HTTP 204 on success. Deletes the document record and its vector chunks.

Source: `DocumentController.delete`, `DocumentService.deleteDocument`.

### Conversations

#### GET /api/conversations

Response: list of `ConversationSummaryResponse(id, title, createdAt, updatedAt)` for the authenticated user.

Source: `ConversationController.list`, `ConversationService.listForUser`.

#### GET /api/conversations/{id}

Response (`ConversationDetailResponse`): `id`, `title`, `createdAt`, `updatedAt`, `messages` (array of `PersistedMessageResponse`).

Failure: 404 if not found or not owned by the caller.

Source: `ConversationController.get`, `ConversationService.getForUser`.

### Admin Users

All under `/api/admin/users`, require `hasRole("ADMIN")`.

#### GET /api/admin/users

Response: list of `AdminUserResponse(id, name, email, role, isAdmin, active, mustChangePassword, tempPasswordExpiresAt, createdAt, updatedAt)`.

Source: `AdminUserController.listUsers`, `AdminUserService.listAllUsers`.

#### GET /api/admin/users/{userId}

Response: `AdminUserResponse`. 404 if not found.

Source: `AdminUserController.getUser`.

#### POST /api/admin/users

Request (`CreateUserRequest`): `name` (≤100), `email`, `role`.

Response (`AdminUserCredentialResponse`): `user` (`AdminUserResponse`) + `temporaryPassword` (string, one-time).

Failure: 409 "Email already registered".

Source: `AdminUserController.createUser`, `AdminUserService.createUser`.

#### POST /api/admin/users/{userId}/reset-password

Response (`AdminUserCredentialResponse`): user + new temporary password.

Failure: 400 "Admins cannot reset their own password"; 404 not found.

Source: `AdminUserController.resetPassword`, `AdminUserService.resetPassword`.

#### PATCH /api/admin/users/{userId}/role

Request (`UpdateUserRoleRequest`): `role`.

Failure: 400 self-modification, admin-role assignment; 403 modifying admin account; 404 not found.

Source: `AdminUserController.updateUserRole`, `AdminUserService.updateUserRole`.

#### PATCH /api/admin/users/{userId}/status

Request (`UpdateUserStatusRequest`): `active` (boolean).

Failure: 400 self-deactivation; 409 last active admin.

Source: `AdminUserController.updateUserStatus`, `AdminUserService.updateUserStatus`.

#### DELETE /api/admin/users/{userId}

HTTP 204. Failure: 400 self-deletion; 409 last active admin.

Source: `AdminUserController.deleteUser`, `AdminUserService.deleteUser`.

### Admin Roles

All under `/api/admin/roles`, require `hasRole("ADMIN")`.

#### GET /api/admin/roles

Response: list of `RoleResponse(id, name, displayName, active, isAdmin, createdAt, updatedAt)`.

#### POST /api/admin/roles

Request (`CreateRoleRequest`): `name` (pattern `^[A-Z][A-Z0-9_]{1,63}$`), `displayName` (≤100), `isAdmin` (boolean).

Failure: 400 invalid name/blank display name; 409 role already exists.

#### PATCH /api/admin/roles/{roleId}

Request (`UpdateRoleRequest`): `displayName` (≤100), `active` (boolean).

Failure: 404 not found; 409 last active admin / users depend on role / documents depend on role / edges reference role.

#### DELETE /api/admin/roles/{roleId}

HTTP 204. Same safety checks as deactivation.

#### GET /api/admin/roles/edges

Response: list of `RoleEdgeResponse(parentRoleId, parentRoleName, childRoleId, childRoleName)`.

#### POST /api/admin/roles/edges

Request (`RoleEdgeRequest`): `parentRoleId`, `childRoleId`.

Failure: 400 self-loop, non-admin→admin; 409 cycle, duplicate, inactive roles; 404 role not found.

#### DELETE /api/admin/roles/edges

Query params: `parentRoleId`, `childRoleId`. HTTP 204. 404 if edge not found.

Source: `AdminRoleController`, `RoleHierarchyService`.

## DTO Reference

| Record | Purpose |
|---|---|
| `AuthResponse` | Login / change-password result |
| `LoginRequest` | Login credentials |
| `ChangePasswordRequest` | Password change |
| `ChatRequest` | Chat question + history + conversationId |
| `ChatResponse` | Chat result |
| `ChatMessage` | History message `{role, content}` |
| `Citation` | `{chunkId, fileName, sectionTitle, snippet}` |
| `ChunkDetailResponse` | Chunk inspection result |
| `DocumentSummaryResponse` | Document listing item |
| `ConversationSummaryResponse` | Conversation list item |
| `ConversationDetailResponse` | Conversation detail with messages |
| `PersistedMessageResponse` | Stored message |
| `ResponseStatus` | enum: ANSWERED, INSUFFICIENT_INFORMATION, ACCESS_RESTRICTED |
| `AdminUserResponse` | Safe user representation |
| `AdminUserCredentialResponse` | User + temporary password |
| `CreateUserRequest` | Admin user creation |
| `UpdateUserRoleRequest` | Role change |
| `UpdateUserStatusRequest` | Activate/deactivate |
| `RoleResponse` | Role representation |
| `CreateRoleRequest` | Role creation |
| `UpdateRoleRequest` | Role update |
| `RoleEdgeRequest` | Edge creation |
| `RoleEdgeResponse` | Edge representation |

## Related Documents

- [authentication-api.md](./authentication-api.md) — Auth endpoint detail.
- [document-api.md](./document-api.md) — Document endpoint detail.
- [chat-api.md](./chat-api.md) — Chat endpoint detail.
- [conversation-api.md](./conversation-api.md) — Conversation endpoint detail.
- [admin-user-api.md](./admin-user-api.md) — Admin user endpoint detail.
- [admin-role-api.md](./admin-role-api.md) — Admin role endpoint detail.
- [validation-rules.md](./validation-rules.md) — Validation rules.
- [error-handling.md](./error-handling.md) — Error handling.
- [frontend-api-integration.md](../04-frontend/frontend-api-integration.md) — Frontend API client.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/` (all six controllers)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/` (all DTO records)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/SecurityConfig.java` (authorization rules)

---
*End of document. Classification: BACKEND — API reference. All endpoints verified against controllers and DTOs.*