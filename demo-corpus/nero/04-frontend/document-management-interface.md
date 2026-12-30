---
title: "Document Management Interface"
document_id: "NERO-04-005"
access_role: "FRONTEND"
tenant_id: "nero"
---

# Document Management Interface

## Purpose and Audience

This document describes the Silo Knowledge Base UI: document upload, listing, filtering, and deletion.

**Audience:** Frontend engineers and support staff.

**Access role:** FRONTEND. Frontend document UI.

## DocsPanel

`silo-frontend/src/components/DocsPanel.jsx` receives `userRole`. It computes `isAdmin = userRole === "ADMIN"`.

### Upload Card (ADMIN only)

Renders when `isAdmin`:
- File input `accept=".md"`.
- Role select populated from `fetchAdminRoles()` (active roles only).
- "Upload & Index" button posts `multipart/form-data` to `/api/docs/upload` with `file` and optional `defaultRole`.
- On success: shows `Uploaded <fileName> (<chunkCount> chunks indexed).`, resets form, reloads docs.
- Role loading states: "Loading roles...", "Roles unavailable (use frontmatter access_role)", "No active roles available (use frontmatter access_role)".

### Document List

- `GET /api/docs` returns documents accessible to the caller's role.
- Client-side search filters by filename (case-insensitive).
- Shows count pill ("N / M" when filtering).
- Table columns: File Name (mono), Role (badge), Chunks, Uploaded, Actions (delete, ADMIN only).
- Empty states: "Loading accessible documents...", "No documents accessible to <role> yet.", "No documents match '...'."

### Delete

- ADMIN clicks "Delete" → confirmation banner ("Delete <fileName> and all of its indexed chunks?").
- Confirm → `DELETE /api/docs/{id}` → reloads docs.
- Error/success banners shown accordingly.

### Non-Admin View

Non-admin users see the document list but not the upload form, delete buttons, or upload-related error/status banners.

## Frontend-Backend Contract

| Frontend action | Backend endpoint | Notes |
|---|---|---|
| List docs | `GET /api/docs` | Role-filtered server-side |
| Upload | `POST /api/docs/upload` | ADMIN only; `.md` only |
| Delete | `DELETE /api/docs/{id}` | ADMIN only |
| Roles for upload | `GET /api/admin/roles` | ADMIN only; active roles |

## Related Documents

- [document-api.md](../03-backend/document-api.md) — Backend document endpoints.
- [document-ingestion-pipeline.md](../02-architecture/document-ingestion-pipeline.md) — Ingestion pipeline.
- [document-access-enforcement.md](../06-security/document-access-enforcement.md) — Document access enforcement.
- [frontend-api-integration.md](./frontend-api-integration.md) — API client.
- [frontend-error-handling.md](./frontend-error-handling.md) — Error handling.
- [document-ingestion-troubleshooting.md](../10-operations/document-ingestion-troubleshooting.md) — Troubleshooting.

## Source Paths

- `silo-frontend/src/components/DocsPanel.jsx`
- `silo-frontend/src/api/client.js`
- `silo-frontend/src/styles.css` (docs styles)

---
*End of document. Classification: FRONTEND — frontend document UI.*