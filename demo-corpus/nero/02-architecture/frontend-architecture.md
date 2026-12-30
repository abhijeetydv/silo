---
title: "Frontend Architecture"
document_id: "NERO-02-003"
access_role: "FRONTEND"
tenant_id: "nero"
---

# Frontend Architecture

## Purpose and Audience

This document describes the Silo frontend: application structure, components, state management, API integration, and routing behavior. It is written for frontend engineers who need to understand, debug, and extend the React application.

**Audience:** Frontend engineers.

**Access role:** FRONTEND. Frontend implementation detail.

## Application Structure

The frontend is a single-page application built with React and Vite, served from `silo-frontend/`. It consumes the Spring Boot backend at `http://localhost:8080` (configurable via `VITE_API_URL`).

```
silo-frontend/src/
├── main.jsx              # React root entry (StrictMode)
├── App.jsx               # Shell: auth state, navigation, tab routing
├── api/client.js         # Axios instance + fetch-based streamChat
├── styles.css            # Design tokens and component styles
└── components/
    ├── SiloLogo.jsx
    ├── AuthForm.jsx              # Login (email + password)
    ├── ChangePasswordForm.jsx    # Mandatory password change
    ├── ChatPanel.jsx             # Chat composer, SSE streaming, citation chips
    ├── CitationDrawer.jsx        # Source chunk inspection dialog
    ├── DocsPanel.jsx             # Document upload, listing, deletion
    ├── AdminPanel.jsx            # Admin shell (users / roles tabs)
    ├── AdminUsersPanel.jsx       # User lifecycle UI
    └── AdminRolesPanel.jsx       # Role and hierarchy DAG UI
```

## High-Level Diagram

```mermaid
flowchart LR
    subgraph Browser [Browser]
        UI[React UI<br/>localhost:5173]
        LS[localStorage<br/>key: silo_auth]
    end

    subgraph API [API client]
        AX[axios instance<br/>baseURL + Bearer interceptor]
        SC[streamChat<br/>native fetch + SSE]
    end

    subgraph Backend [Backend (localhost:8080)]
        EP[REST endpoints<br/>/api/*]
        SSE[SSE endpoint<br/>/api/chat/stream]
    end

    UI -->|read/write token| LS
    UI -->|HTTP requests| AX
    AX -->|Authorization: Bearer| EP
    UI -->|POST + signal| SC
    SC -->|text/event-stream| SSE
    EP --> AX
```

## Core Modules

### App.jsx

The application shell owns:
- Authentication state (`auth`) loaded from `localStorage` (`silo_auth` key).
- Active tab (`chat`, `docs`, `admin`).
- Conversation state (`messages`, `activeConversationId`, `conversations`).
- Selected citation (`selectedCitation`).
- Session message (shown after logout / session expiry).

Navigation items:
| Tab | Label | Admin-only? |
|---|---|---|
| chat | Ask Silo | No |
| docs | Knowledge Base | No |
| admin | Role management & access governance | Yes |

The admin tab is hidden unless `auth.role === "ADMIN"`.

When `auth.mustChangePassword === true`, the shell renders `ChangePasswordForm` instead of the main workspace. When there is no `auth`, it renders `AuthForm`.

### api/client.js

An axios instance with:
- **Request interceptor:** attaches `Authorization: Bearer <token>` from `getStoredAuth()`.
- **Response interceptor:** on HTTP 401 (except login, and except change-password with a JSON error body), calls `triggerUnauthorized()`, which clears `localStorage`, invokes the `onUnauthorizedHandler`, and navigates the app back to the login screen.

Exported functions:
- `getStoredAuth()` / `setStoredAuth(auth)` — localStorage persistence.
- `setUnauthorizedHandler(handler)` — session-expiry callback.
- `changePassword(currentPassword, newPassword)` — `POST /api/auth/change-password`.
- `fetchConversations()` / `fetchConversation(id)` — conversation list and detail.
- `fetchAdminUsers()`, `createAdminUser(...)`, `getAdminUser(id)`, `updateAdminUserRole(...)`, `resetAdminUserPassword(id)`, `updateAdminUserStatus(id, active)`, `deleteAdminUser(id)`.
- `fetchAdminRoles()`, `createAdminRole(...)`, `updateAdminRole(id, ...)`, `deleteAdminRole(id)`.
- `fetchRoleHierarchyEdges()`, `addRoleHierarchyEdge(...)`, `removeRoleHierarchyEdge(...)`.
- `streamChat(question, { conversationId, history, onToken, onDone, onError, signal })` — native `fetch` to `/api/chat/stream` with manual SSE frame parsing (`event:` / `data:` lines, frames separated by blank lines).

### Components

| Component | Responsibility |
|---|---|
| `AuthForm` | Login form; posts to `/api/auth/login`; handles 403 as "access denied" |
| `ChangePasswordForm` | Mandatory password change UI; client-side password policy checklist matching `PasswordPolicy` |
| `ChatPanel` | Chat composer, SSE streaming via `streamChat`, message rendering, citation chips, thinking indicator |
| `CitationDrawer` | Dialog that fetches `GET /api/docs/chunks/{chunkId}` and displays chunk content, role, section title, chunk index |
| `DocsPanel` | Document upload (`.md` only), role-based listing, delete confirmation; admin-only upload controls |
| `AdminPanel` | Tab shell: user management + roles & access management |
| `AdminUsersPanel` | User list, create user, role/status toggles, delete, password reset, detail view, temporary password modal |
| `AdminRolesPanel` | Role list, create/edit role, activate/deactivate/delete, add/remove hierarchy edges, DAG access overview |

## State Management

State is local React state (`useState`, `useCallback`, `useEffect`, `useRef`) within `App.jsx` and child components. There is no external state-management library (no Redux, Zustand, or Context beyond prop drilling). Authentication state persists in `localStorage`.

Key state transitions:
- `null → auth` on successful login (`handleAuthSuccess` calls `setStoredAuth`).
- `auth → null` on logout or session expiry (`handleLogout` / `onUnauthorizedHandler`).
- `mustChangePassword=true` renders the change-password form; after success, `handleAuthSuccess` reloads conversations.

## API Integration

All backend calls originate from `api/client.js` or `ChatPanel.streamChat`.

| Frontend call | Backend endpoint | Used by |
|---|---|---|
| `api.post("/api/auth/login", ...)` | `POST /api/auth/login` | `AuthForm` |
| `changePassword(...)` | `POST /api/auth/change-password` | `ChangePasswordForm` |
| `api.get("/api/conversations")` | `GET /api/conversations` | `App` |
| `api.get("/api/conversations/${id}")` | `GET /api/conversations/{id}` | `App.handleSelectConversation` |
| `api.get("/api/docs")` | `GET /api/docs` | `DocsPanel` |
| `api.post("/api/docs/upload", formData)` | `POST /api/docs/upload` | `DocsPanel.handleUpload` |
| `api.delete("/api/docs/${id}")` | `DELETE /api/docs/{documentId}` | `DocsPanel.handleConfirmDelete` |
| `api.get("/api/docs/chunks/${id}")` | `GET /api/docs/chunks/{chunkId}` | `CitationDrawer` |
| `api.get("/api/admin/users")` | `GET /api/admin/users` | `AdminUsersPanel` |
| `api.post("/api/admin/users", ...)` | `POST /api/admin/users` | `AdminUsersPanel.handleCreateUser` |
| `api.post("/api/admin/users/${id}/reset-password")` | `POST /api/admin/users/{id}/reset-password` | `AdminUsersPanel` |
| `api.patch("/api/admin/users/${id}/role", ...)` | `PATCH /api/admin/users/{id}/role` | `AdminUsersPanel` |
| `api.patch("/api/admin/users/${id}/status", ...)` | `PATCH /api/admin/users/{id}/status` | `AdminUsersPanel` |
| `api.delete("/api/admin/users/${id}")` | `DELETE /api/admin/users/{id}` | `AdminUsersPanel` |
| `api.get("/api/admin/roles")` | `GET /api/admin/roles` | `AdminRolesPanel`, `DocsPanel` (roles for upload) |
| `api.post("/api/admin/roles", ...)` | `POST /api/admin/roles` | `AdminRolesPanel` |
| `api.patch("/api/admin/roles/${id}", ...)` | `PATCH /api/admin/roles/{id}` | `AdminRolesPanel` |
| `api.delete("/api/admin/roles/${id}")` | `DELETE /api/admin/roles/{id}` | `AdminRolesPanel` |
| `api.get("/api/admin/roles/edges")` | `GET /api/admin/roles/edges` | `AdminRolesPanel` |
| `api.post("/api/admin/roles/edges", ...)` | `POST /api/admin/roles/edges` | `AdminRolesPanel.handleAddEdge` |
| `api.delete("/api/admin/roles/edges", {params})` | `DELETE /api/admin/roles/edges` | `AdminRolesPanel.handleConfirmRemoveEdge` |
| `streamChat(...)` | `POST /api/chat/stream` (SSE) | `ChatPanel.submitQuestion` |

## Error Handling

- `extractApiError(err, fallback)` normalizes error messages from response bodies (`data.message`, `data.error`, string body) or falls back to `err.message`.
- `AuthForm` shows server messages or a generic "Authentication failed"; 403 is mapped to "Access denied. Your account may be deactivated or credentials expired."
- `ChangePasswordForm` maps 401 to "Incorrect current temporary password." and 403 to expired-temporary-password guidance.
- `ChatPanel` marks failed messages with `error: true`, `status: "INSUFFICIENT_INFORMATION"`, and shows "Failed to query Silo." or the server message.
- `streamChat` throws "Stream ended unexpectedly." if no terminal SSE event is received.
- `DocsPanel` and admin panels show error banners with retry buttons.

## Loading States

- `loading` flags on forms and panels disable inputs during mutations.
- `ChatPanel` disables the send button while streaming and shows "Streaming...".
- `AdminRolesPanel` and `AdminUsersPanel` show "Loading..." states and disable controls while `rolesLoading` or `actionBusyId` is set.

## Styling Conventions

- `styles.css` defines CSS custom properties (`--bg`, `--surface`, `--emerald`, `--danger`, `--warning`, `--radius-sm`, `--radius-md`, font stacks).
- Dark theme: background `#090B0A`, surface `#111512`, text `#E8EEE9`.
- Components use BEM-like class names (`panel-card`, `docs-table`, `citation-chip`, `dag-node-card`).
- Role badges use `role-${role.toLowerCase()}` modifier classes (`role-intern`, `role-backend`, `role-admin`).
- Responsive: sidebar collapses below 768px; citation drawer becomes a bottom sheet on mobile.

## Related Documents

- [system-architecture.md](./system-architecture.md) — System-wide view.
- [frontend-api-integration.md](../04-frontend/frontend-api-integration.md) — API integration detail.
- [chat-interface.md](../04-frontend/chat-interface.md) — Chat UI behavior.
- [document-management-interface.md](../04-frontend/document-management-interface.md) — Docs UI.
- [admin-user-management.md](../04-frontend/admin-user-management.md) — Admin UI.
- [role-management-interface.md](../04-frontend/role-management-interface.md) — Roles UI.
- [frontend-error-handling.md](../04-frontend/frontend-error-handling.md) — Error handling.
- [authentication-and-session-management.md](../04-frontend/authentication-and-session-management.md) — Session handling.
- [application-navigation.md](../04-frontend/application-navigation.md) — Navigation.

## Source Paths

- `silo-frontend/src/App.jsx`
- `silo-frontend/src/api/client.js`
- `silo-frontend/src/main.jsx`
- `silo-frontend/src/styles.css`
- `silo-frontend/src/components/AuthForm.jsx`
- `silo-frontend/src/components/ChangePasswordForm.jsx`
- `silo-frontend/src/components/ChatPanel.jsx`
- `silo-frontend/src/components/CitationDrawer.jsx`
- `silo-frontend/src/components/DocsPanel.jsx`
- `silo-frontend/src/components/AdminPanel.jsx`
- `silo-frontend/src/components/AdminUsersPanel.jsx`
- `silo-frontend/src/components/AdminRolesPanel.jsx`
- `silo-frontend/src/components/SiloLogo.jsx`

---
*End of document. Classification: FRONTEND — frontend implementation.*