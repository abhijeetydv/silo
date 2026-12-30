---
title: "Admin User Management Interface"
document_id: "NERO-04-006"
access_role: "ADMIN"
tenant_id: "nero"
---

# Admin User Management Interface

## Purpose and Audience

This document describes the Admin User Management UI: user listing, creation, role/status changes, password reset, deletion, and user details.

**Audience:** Frontend engineers and administrators.

**Access role:** ADMIN. Account administration UI.

**Note:** This document describes the frontend UI for admin user management. The backend endpoints are documented in [admin-user-api.md](../03-backend/admin-user-api.md). Both are gated behind the ADMIN role.

## AdminPanel

`silo-frontend/src/components/AdminPanel.jsx` renders two sub-tabs:
- "User Management" → `AdminUsersPanel` (this document).
- "Roles & Access Management" → `AdminRolesPanel` ([role-management-interface.md](./role-management-interface.md)).

## AdminUsersPanel

`silo-frontend/src/components/AdminUsersPanel.jsx` receives `currentUserEmail`.

### State

- `users`, `roles`, `loading`, `loadError`, `rolesLoading`, `rolesError`.
- Create form state: `showCreateForm`, `createName`, `createEmail`, `createRole`, `creating`.
- Pending role selections: `pendingRoles` (id → role).
- Confirm action: `confirmAction` (type + user + next value).
- `actionBusyId`, `oneTimeCredential`, `copiedCredential`.
- `detailUser`, `detailLoadingId`.
- `status`, `error`.

### Derived

- `activeRoles = roles.filter(r => r.active)`.
- `activeNonAdminRoles = activeRoles.filter(r => !r.isAdmin && r.name !== "ADMIN")`.

### User List Table

Columns: Name, Email, Role, Status, Change Role, Actions.

Per row:
- Role badge (`role-<role.toLowerCase()>`); admin targets also show an `ADMIN` badge.
- Status badge (`active`/`inactive`/`pending-reset`).
- "Protected" for admin targets and self (no role change).
- Role select + "Apply" for editable users (active non-admin, non-self roles).
- Action buttons: Details, Reset Password, Deactivate/Reactivate, Delete (not for self).
- Buttons disabled while `actionBusyId` is set.

### Confirm Actions

| Type | Confirmation | Effect |
|---|---|---|
| role | Change <email> from <role> to <nextRole>? | `PATCH /api/admin/users/{id}/role` |
| reset-password | Reset password for <email>? Generates a new one-time temporary password and invalidates active sessions. | `POST /api/admin/users/{id}/reset-password` |
| toggle-status | Reactivate/Deactivate <email>? (deactivation: they will no longer be able to sign in) | `PATCH /api/admin/users/{id}/status` |
| delete | Permanently delete <email>? This action cannot be undone. | `DELETE /api/admin/users/{id}` |

### Create User Form

Fields: Name, Email, Role (active non-admin roles available in UI; server validates active role).
Submit → `POST /api/admin/users` → shows credential modal with the temporary password.

### Credential Modal

- Title: "Account Created — Temporary Password" or "Temporary Password Issued".
- Shows the temporary password in a code box.
- "Copy" button (clipboard API) → "Copied" for 2 seconds.
- Expires timestamp.
- Note: "This temporary password will not be displayed again after you close this dialog. The user must change it upon signing in."

### User Details

- Detail card: User ID, Role, Admin (Yes/No), Status, Password Reset Required, Temp Password Expires, Created At, Updated At.

### Loading and Error States

- "Loading users..." / "Failed to load users." with Retry.
- Roles error disables creation and updates until roles load.

## Related Documents

- [admin-user-api.md](../03-backend/admin-user-api.md) — Backend admin user endpoints.
- [password-and-account-lifecycle.md](../06-security/password-and-account-lifecycle.md) — Temporary passwords and account lifecycle.
- [role-management-interface.md](./role-management-interface.md) — Admin roles UI.
- [frontend-api-integration.md](./frontend-api-integration.md) — API client.
- [frontend-error-handling.md](./frontend-error-handling.md) — Error handling.

## Source Paths

- `silo-frontend/src/components/AdminUsersPanel.jsx`
- `silo-frontend/src/components/AdminPanel.jsx`
- `silo-frontend/src/api/client.js`
- `silo-frontend/src/styles.css`

---
*End of document. Classification: ADMIN — admin user management UI.*