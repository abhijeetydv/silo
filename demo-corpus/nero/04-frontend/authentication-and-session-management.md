---
title: "Frontend Authentication and Session Management"
document_id: "NERO-04-003"
access_role: "FRONTEND"
tenant_id: "nero"
---

# Frontend Authentication and Session Management

## Purpose and Audience

This document describes how the Silo frontend manages authentication state, stores the JWT, handles login and mandatory password change, and reacts to session expiry.

**Audience:** Frontend engineers and support staff troubleshooting login/session issues.

**Access role:** FRONTEND. Frontend session handling.

## Auth Storage

`silo-frontend/src/api/client.js`:

- `AUTH_STORAGE_KEY = "silo_auth"`.
- `getStoredAuth()` — reads and parses `localStorage.getItem("silo_auth")`; returns `null` on parse failure.
- `setStoredAuth(auth)` — if `auth` is truthy, resets `handlingUnauthorized = false` and stores `JSON.stringify(auth)`; otherwise removes the key.
- The stored value is the `AuthResponse` from the backend: `{ token, name, email, role, mustChangePassword }`.

## API Client

An axios instance (`api`) with base URL `VITE_API_URL || "http://localhost:8080"`.

### Request Interceptor

Attaches `Authorization: Bearer <token>` to every request when stored auth has a token.

### Response Interceptor

On error:
- If status is 401, the endpoint is not `/api/auth/login`, and it is not the change-password endpoint with a JSON error body → `triggerUnauthorized()`.
- `triggerUnauthorized()`: if not already handling, sets `handlingUnauthorized = true`, clears stored auth (`setStoredAuth(null)`), and invokes `onUnauthorizedHandler`.

`extractApiError(err, fallback)` normalizes error messages from `data.message`, `data.error`, string bodies, or `err.message`.

## Login Flow

`AuthForm.jsx`:
- POST `/api/auth/login` with `{ email, password }`.
- On success, calls `onAuthSuccess(data)` → `App.handleAuthSuccess` → `setStoredAuth(data)` + `setAuth(data)`.
- On error, shows `serverMsg` or maps 403 to "Access denied. Your account may be deactivated or credentials expired." or a generic "Authentication failed".

## Mandatory Password Change

When `auth.mustChangePassword === true`, `App` renders `ChangePasswordForm` instead of the workspace:
- The user must supply current (temporary) password, new password, and confirmation.
- Client-side password policy checklist mirrors the server `PasswordPolicy` (8–100 chars, upper/lower/digit/special, no whitespace).
- POST `/api/auth/change-password` with `{ currentPassword, newPassword }`.
- On success → `onPasswordChanged(data)` → `handleAuthSuccess` → workspace loads, conversations load.
- 401 → "Incorrect current temporary password."
- 403 → "Your temporary password has expired or access is denied..."

## Session Expiry

`App.jsx` registers `setUnauthorizedHandler`:
- Clears `auth`, `messages`, `conversations`, `activeConversationId`, `selectedCitation`.
- Resets tab to "chat", closes mobile nav.
- Sets `sessionMessage` to "Session expired. Please sign in again."

Triggered by:
- axios 401 interceptor.
- `streamChat` 401 response ("Session expired. Please sign in again.").

After expiry, the user sees `AuthForm` with the session message banner.

## Sign Out

`handleLogout`:
- Clears `setStoredAuth(null)`, `auth`, messages, conversations, active conversation, selected citation.
- Resets tab to "chat", closes mobile nav, clears session message.

## Related Documents

- [authentication-api.md](../03-backend/authentication-api.md) — Backend auth endpoints.
- [authentication-architecture.md](../02-architecture/authentication-architecture.md) — Backend auth design.
- [password-and-account-lifecycle.md](../06-security/password-and-account-lifecycle.md) — Temporary passwords.
- [frontend-development-guide.md](./frontend-development-guide.md) — Build and run.
- [frontend-api-integration.md](./frontend-api-integration.md) — API client.
- [frontend-error-handling.md](./frontend-error-handling.md) — Error handling.
- [authentication-troubleshooting.md](../10-operations/authentication-troubleshooting.md) — Troubleshooting.

## Source Paths

- `silo-frontend/src/api/client.js` (`getStoredAuth`, `setStoredAuth`, `triggerUnauthorized`, `setUnauthorizedHandler`, `extractApiError`, `changePassword`)
- `silo-frontend/src/App.jsx` (auth state, `handleAuthSuccess`, `handleLogout`, `onUnauthorizedHandler`)
- `silo-frontend/src/components/AuthForm.jsx`
- `silo-frontend/src/components/ChangePasswordForm.jsx`

---
*End of document. Classification: FRONTEND — frontend session handling.*