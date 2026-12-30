---
title: "Frontend API Integration"
document_id: "NERO-04-008"
access_role: "FRONTEND"
tenant_id: "nero"
---

# Frontend API Integration

## Purpose and Audience

This document describes how the Silo frontend calls the backend API: the axios client, authentication interceptor, SSE streaming, and every API function with its endpoint.

**Audience:** Frontend engineers integrating or debugging API calls.

**Access role:** FRONTEND. Frontend API integration.

## API Client (`api/client.js`)

### Base URL

`API_BASE_URL = import.meta.env.VITE_API_URL || "http://localhost:8080"`.

### Axios Instance

- `api = axios.create({ baseURL: API_BASE_URL })`.
- Request interceptor attaches `Authorization: Bearer <token>` from `getStoredAuth()`.
- Response interceptor handles 401 → `triggerUnauthorized()` (except login, and except change-password with JSON error body).

### Auth Storage

- `getStoredAuth()` / `setStoredAuth(auth)` — localStorage key `silo_auth`.
- `setUnauthorizedHandler(handler)` / `onUnauthorizedHandler`.
- `triggerUnauthorized()` — clears auth, invokes handler.

### Error Normalization

`extractApiError(err, fallback = "Request failed.")` — reads `data.message`, `data.error`, string body, or `err.message`.

## API Function Index

| Function | Endpoint | Method | Component |
|---|---|---|---|
| `changePassword(cp, np)` | `/api/auth/change-password` | POST | ChangePasswordForm |
| `fetchConversations()` | `/api/conversations` | GET | App |
| `fetchConversation(id)` | `/api/conversations/${id}` | GET | App |
| `fetchAdminUsers()` | `/api/admin/users` | GET | AdminUsersPanel |
| `createAdminUser({name, email, role})` | `/api/admin/users` | POST | AdminUsersPanel |
| `getAdminUser(id)` | `/api/admin/users/${id}` | GET | AdminUsersPanel |
| `updateAdminUserRole(id, role)` | `/api/admin/users/${id}/role` | PATCH | AdminUsersPanel |
| `resetAdminUserPassword(id)` | `/api/admin/users/${id}/reset-password` | POST | AdminUsersPanel |
| `updateAdminUserStatus(id, active)` | `/api/admin/users/${id}/status` | PATCH | AdminUsersPanel |
| `deleteAdminUser(id)` | `/api/admin/users/${id}` | DELETE | AdminUsersPanel |
| `fetchAdminRoles()` | `/api/admin/roles` | GET | AdminRolesPanel, DocsPanel |
| `createAdminRole({name, displayName, isAdmin})` | `/api/admin/roles` | POST | AdminRolesPanel |
| `updateAdminRole(id, {displayName, active})` | `/api/admin/roles/${id}` | PATCH | AdminRolesPanel |
| `deleteAdminRole(id)` | `/api/admin/roles/${id}` | DELETE | AdminRolesPanel |
| `fetchRoleHierarchyEdges()` | `/api/admin/roles/edges` | GET | AdminRolesPanel |
| `addRoleHierarchyEdge(pid, cid)` | `/api/admin/roles/edges` | POST | AdminRolesPanel |
| `removeRoleHierarchyEdge(pid, cid)` | `/api/admin/roles/edges` | DELETE | AdminRolesPanel |
| `streamChat(...)` | `/api/chat/stream` | POST (SSE) | ChatPanel |

### `streamChat(question, { conversationId, history, onToken, onDone, onError, signal })`

- Native `fetch` (not axios) to `${API_BASE_URL}/api/chat/stream`.
- Headers: `Content-Type: application/json`, `Authorization: Bearer <token>` if present.
- Body: `{ question, history, conversationId? }`.
- 401 → `triggerUnauthorized()`, throws "Session expired. Please sign in again."
- Non-ok or no body → throws "Failed to query Silo." or server message.
- Manual SSE parsing: splits on `\n\n`, parses `event:`/`data:` lines.
- `token` event → `onToken(payload.text)`.
- `done` event → `onDone(payload)`.
- `error` event → `onError(payload.message)`.
- Missing terminal event → throws "Stream ended unexpectedly."
- `signal` (AbortController) passed to `fetch`.

## Default Role Selection (DocsPanel)

`fetchAdminRoles()` filters `data.filter(r => r.active)` for the upload role select. If roles fail to load, the UI suggests using frontmatter `access_role`.

## Related Documents

- [frontend-development-guide.md](./frontend-development-guide.md) — Build and run.
- [frontend-architecture.md](../02-architecture/frontend-architecture.md) — Architecture overview.
- [authentication-and-session-management.md](./authentication-and-session-management.md) — Auth state.
- [api-reference.md](../03-backend/api-reference.md) — Backend endpoint reference.
- [authentication-api.md](../03-backend/authentication-api.md) — Auth endpoints.
- [document-api.md](../03-backend/document-api.md) — Document endpoints.
- [chat-api.md](../03-backend/chat-api.md) — Chat endpoints.
- [conversation-api.md](../03-backend/conversation-api.md) — Conversation endpoints.
- [admin-user-api.md](../03-backend/admin-user-api.md) — Admin user endpoints.
- [admin-role-api.md](../03-backend/admin-role-api.md) — Admin role endpoints.
- [frontend-error-handling.md](./frontend-error-handling.md) — Error handling.

## Source Paths

- `silo-frontend/src/api/client.js`
- `silo-frontend/src/components/DocsPanel.jsx`
- `silo-frontend/src/components/AdminUsersPanel.jsx`
- `silo-frontend/src/components/AdminRolesPanel.jsx`
- `silo-frontend/src/components/ChatPanel.jsx`
- `silo-frontend/src/App.jsx`

---
*End of document. Classification: FRONTEND — frontend API integration.*