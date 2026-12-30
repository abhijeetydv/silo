---
title: "Frontend Error Handling"
document_id: "NERO-04-009"
access_role: "FRONTEND"
tenant_id: "nero"
---

# Frontend Error Handling

## Purpose and Audience

This document describes how the Silo frontend handles and surfaces errors: API error normalization, session expiry, per-component error behavior, and user-facing messages.

**Audience:** Frontend engineers and support staff.

**Access role:** FRONTEND. Frontend error handling.

## Error Normalization (`extractApiError`)

`silo-frontend/src/api/client.js`:

```js
export function extractApiError(err, fallback = "Request failed.")
```

Priority:
1. `data` is a non-empty trimmed string → return it.
2. `data.message` is a non-empty trimmed string → return it.
3. `data.error` is a non-empty trimmed string → return it.
4. `err.message` is a non-empty trimmed string → return it.
5. Otherwise → `fallback`.

## Session Expiry

`triggerUnauthorized()` (in `api/client.js`):
- Sets `handlingUnauthorized = true`.
- Clears `localStorage` (`setStoredAuth(null)`).
- Invokes `onUnauthorizedHandler`.

`App.jsx` sets `onUnauthorizedHandler` to clear all auth/UI state and show "Session expired. Please sign in again."

Triggered by:
- axios 401 response interceptor (except login and change-password-with-JSON-body).
- `streamChat` 401 response.

## Per-Component Error Behavior

### AuthForm

- Server message from `err.response?.data?.message || err.response?.data?.error`.
- 403 → "Access denied. Your account may be deactivated or credentials expired."
- Otherwise → "Authentication failed".
- Displayed in an `error-banner`.

### ChangePasswordForm

- Server message, else:
  - 401 → "Incorrect current temporary password."
  - 403 → "Your temporary password has expired or access is denied. Please sign out and contact an administrator."
  - Else → "Failed to update password. Please try again."
- Client-side validation: "New password does not meet all security requirements." / "New password and confirmation do not match."

### ChatPanel

- On stream error or catch: sets `error: true`, `status: "INSUFFICIENT_INFORMATION"`, text = `err.message || "Failed to query Silo."`.
- AbortError is ignored (user-initiated cancellation).

### CitationDrawer

- Fetch failure → "Unable to load source chunk." (or server message).
- Displayed in an `error-banner`.

### DocsPanel

- Load error → "Failed to load documents." with Retry button.
- Upload error → `err.response?.data?.message || .error || "Upload failed."`.
- Roles error → "Failed to load roles." with Retry Roles.

### AdminUsersPanel / AdminRolesPanel

- Load errors → error banners with Retry / Retry Roles.
- Action errors → per-action fallback messages (e.g., "Failed to create user.", "Failed to delete role.").
- Roles error disables user creation and role updates.

## Error Presentation Patterns

- `error-banner` (role="alert") for errors.
- `success-banner` (role="status") for success messages.
- `confirm-delete-banner` for destructive confirmations.
- Buttons disabled during `loading`/`creating`/`actionBusyId` states to prevent duplicate submissions.

## Related Documents

- [error-handling.md](../03-backend/error-handling.md) — Backend error handling.
- [validation-rules.md](../03-backend/validation-rules.md) — Validation rules.
- [authentication-api.md](../03-backend/authentication-api.md) — Auth failure scenarios.
- [document-api.md](../03-backend/document-api.md) — Document failure scenarios.
- [chat-api.md](../03-backend/chat-api.md) — Chat failure scenarios.
- `silo-frontend/src/api/client.js` — `extractApiError`, `triggerUnauthorized`.

## Source Paths

- `silo-frontend/src/api/client.js` (`extractApiError`, `triggerUnauthorized`, response interceptor)
- `silo-frontend/src/components/AuthForm.jsx`
- `silo-frontend/src/components/ChangePasswordForm.jsx`
- `silo-frontend/src/components/ChatPanel.jsx`
- `silo-frontend/src/components/CitationDrawer.jsx`
- `silo-frontend/src/components/DocsPanel.jsx`
- `silo-frontend/src/components/AdminUsersPanel.jsx`
- `silo-frontend/src/components/AdminRolesPanel.jsx`
- `silo-frontend/src/App.jsx`
- `silo-frontend/src/styles.css` (error-banner styles)

---
*End of document. Classification: FRONTEND — frontend error handling.*