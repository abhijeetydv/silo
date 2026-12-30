---
title: "Application Navigation"
document_id: "NERO-04-002"
access_role: "FRONTEND"
tenant_id: "nero"
---

# Application Navigation

## Purpose and Audience

This document describes the Silo frontend navigation: tabs, role-based visibility, layout, and the auth-gated shell.

**Audience:** Frontend engineers and designers.

**Access role:** FRONTEND. Frontend navigation.

## Navigation Structure

`App.jsx` defines `NAV_ITEMS`:

```jsx
const NAV_ITEMS = [
  { id: "chat", label: "Ask Silo", subtitle: "Query authorized engineering docs, APIs, and runbooks" },
  { id: "docs", label: "Knowledge Base", subtitle: "Browse and manage role-isolated documentation" },
  { id: "admin", label: "Admin", subtitle: "Role management & access governance", adminOnly: true },
];
```

## Role-Based Visibility

- `chat` and `docs` are visible to all authenticated users.
- `admin` is visible only when `auth.role === "ADMIN"`.

```jsx
const visibleNav = NAV_ITEMS.filter((item) => !item.adminOnly || isAdmin);
```

If the active tab is not in `visibleNav`, the first visible tab is selected.

## Layout

The shell (`App.jsx`) renders:

- **Sidebar:** brand, navigation items, recent chats list (chat tab only), user identity card (name, email, role badge), sign-out button.
- **Main column:** workspace header (title, subtitle, user/role) and the active tab view.
- **Mobile:** collapsible sidebar, mobile nav backdrop, bottom-sheet citation drawer on small screens.

## Tab Views

| Tab | Component | Props | Description |
|---|---|---|---|
| chat | `ChatPanel` | userName, userRole, conversationId, onConversationUpdated, messages, setMessages, selectedChunkId, onSelectCitation | Chat composer, streaming, citations |
| docs | `DocsPanel` | userRole | Document upload, listing, deletion |
| admin | `AdminPanel` | currentUserEmail | Admin shell: users + roles tabs |

## Auth-Gated Rendering

`App.jsx` renders different UI based on auth state:

1. `!auth` → `AuthForm` (login).
2. `auth.mustChangePassword === true` → `ChangePasswordForm` (mandatory password change).
3. Otherwise → main workspace with navigation.

## Recent Chats

In the chat tab, the sidebar shows recent conversations (`conversations` state, loaded via `fetchConversations()`). Selecting a conversation calls `fetchConversation(id)` and populates the chat messages.

## Header

The workspace header shows the active tab's label and subtitle, plus the current user's name and role badge.

## Related Documents

- [frontend-development-guide.md](./frontend-development-guide.md) — Build and run.
- [frontend-architecture.md](../02-architecture/frontend-architecture.md) — Architecture overview.
- [authentication-and-session-management.md](./authentication-and-session-management.md) — Auth state gating.
- [chat-interface.md](./chat-interface.md) — Chat tab.
- [document-management-interface.md](./document-management-interface.md) — Docs tab.
- [admin-user-management.md](./admin-user-management.md) — Admin users tab.
- [role-management-interface.md](./role-management-interface.md) — Admin roles tab.

## Source Paths

- `silo-frontend/src/App.jsx`
- `silo-frontend/src/components/AdminPanel.jsx`
- `silo-frontend/src/styles.css`

---
*End of document. Classification: FRONTEND — frontend navigation.*