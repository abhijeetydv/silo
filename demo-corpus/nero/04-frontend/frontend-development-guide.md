---
title: "Frontend Development Guide"
document_id: "NERO-04-001"
access_role: "FRONTEND"
tenant_id: "nero"
---

# Frontend Development Guide

## Purpose and Audience

This guide explains how to build, run, and modify the Silo frontend. It is written for frontend engineers joining the Silo team.

**Audience:** Frontend engineers.

**Access role:** FRONTEND. Frontend implementation and build procedures.

## Project Layout

```
silo-frontend/
├── index.html
├── vite.config.js
├── package.json
├── src/
│   ├── main.jsx            # React root entry (StrictMode)
│   ├── App.jsx             # Shell: auth state, navigation, tab routing
│   ├── api/client.js       # Axios instance + fetch-based streamChat
│   ├── styles.css          # Design tokens and component styles
│   └── components/
│       ├── SiloLogo.jsx
│       ├── AuthForm.jsx
│       ├── ChangePasswordForm.jsx
│       ├── ChatPanel.jsx
│       ├── CitationDrawer.jsx
│       ├── DocsPanel.jsx
│       ├── AdminPanel.jsx
│       ├── AdminUsersPanel.jsx
│       └── AdminRolesPanel.jsx
```

## Build and Run

### Prerequisites

- Node.js and npm (or yarn).
- Backend running on `http://localhost:8080` (or set `VITE_API_URL`).

### Install

```bash
cd silo-frontend
npm install
```

### Run

```bash
npm run dev
```

The dev server starts on `http://localhost:5173` by default (Vite). Configure `VITE_API_URL` in `.env` if the backend is on a different host.

### Build

```bash
npm run build
```

Output goes to `dist/`.

## Coding Conventions

- Framework: React (functional components, hooks).
- Build tool: Vite.
- HTTP: axios for REST (`api/client.js`), native `fetch` for SSE streaming (`streamChat`).
- Markdown rendering: `react-markdown` with `remark-gfm`.
- Styling: CSS custom properties in `styles.css` (dark theme); BEM-like class names.
- No external state-management library (no Redux/Zustand); state is local React state with `localStorage` persistence for auth.
- Components are default-exported and receive props.

## Authentication State

`App.jsx` owns `auth` (loaded from `localStorage` key `silo_auth` on init). The shape is the `AuthResponse` from the backend: `{ token, name, email, role, mustChangePassword }`.

State transitions:
- `null` → `auth` on successful login (`handleAuthSuccess` → `setStoredAuth`).
- `auth` → `null` on logout or session expiry (`handleLogout` / `onUnauthorizedHandler`).
- `auth.mustChangePassword === true` renders `ChangePasswordForm` instead of the workspace.

## Navigation

`App.jsx` defines `NAV_ITEMS`:

| Tab | Label | Admin-only |
|---|---|---|
| chat | Ask Silo | No |
| docs | Knowledge Base | No |
| admin | Role management & access governance | Yes |

The admin tab is hidden unless `auth.role === "ADMIN"`. Selecting "chat" resets the active conversation.

## Styling

`styles.css` defines CSS custom properties:
- `--bg` (#090B0A), `--surface` (#111512), `--surface-elevated` (#191F1B), `--border` (#29332C).
- `--text-primary` (#E8EEE9), `--text-secondary` (#929C94), `--text-muted` (#68736B).
- `--emerald` (#34D399), `--danger` (#F87171), `--warning` (#FBBF24).
- `--radius-sm` (8px), `--radius-md` (10px).
- Fonts: Geist / Geist Mono with system fallbacks.

Role badges use `role-${role.toLowerCase()}` modifier classes (`role-intern`, `role-backend`, `role-admin`).

## Adding a Feature

1. Add a component under `src/components/`.
2. Add API functions to `src/api/client.js` if a new endpoint is needed.
3. Wire navigation in `App.jsx` if a new tab is needed.
4. Add styles to `styles.css` following the existing token conventions.
5. Test against the running backend.

## Related Documents

- [frontend-api-integration.md](./frontend-api-integration.md) — API client and endpoints.
- [application-navigation.md](./application-navigation.md) — Navigation structure.
- [authentication-and-session-management.md](./authentication-and-session-management.md) — Auth state.
- [chat-interface.md](./chat-interface.md) — Chat UI.
- [document-management-interface.md](./document-management-interface.md) — Docs UI.
- [admin-user-management.md](./admin-user-management.md) — Admin users UI.
- [role-management-interface.md](./role-management-interface.md) — Admin roles UI.
- [frontend-error-handling.md](./frontend-error-handling.md) — Error handling.
- [frontend-architecture.md](../02-architecture/frontend-architecture.md) — Architecture overview.

## Source Paths

- `silo-frontend/package.json`
- `silo-frontend/vite.config.js`
- `silo-frontend/src/main.jsx`
- `silo-frontend/src/App.jsx`
- `silo-frontend/src/api/client.js`
- `silo-frontend/src/styles.css`
- `silo-frontend/src/components/`

---
*End of document. Classification: FRONTEND — frontend development procedures.*