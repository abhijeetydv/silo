---
title: "Common Failures"
document_id: "NERO-10-002"
access_role: "SUPPORT"
tenant_id: "nero"
---

# Common Failures

## Purpose and Audience

This document lists common Silo failures, their symptoms, likely causes, and first-response actions.

**Audience:** Support engineers.

**Access role:** SUPPORT. Common failure guidance.

## Failure Index

| Failure | Symptom | First response |
|---|---|---|
| Backend won't start | Application exits on startup | Check `.env`, database connectivity, Flyway |
| Login rejected | 401/403 on `/api/auth/login` | Check credentials, account active, role active, temp password |
| Restricted session | 403 "Password change required" | User must change password |
| Document upload fails | 400/409 on `/api/docs/upload` | Check `.md`, frontmatter, duplicate content |
| Chat insufficient context | "I don't have enough information..." | Check documents, role access, threshold |
| Stream fails | "Stream ended unexpectedly" | Check backend logs, SSE, timeout |
| Citation 403 | 403 on `/api/docs/chunks/{id}` | Check caller role vs chunk role |
| Admin action fails | 403/409 on `/api/admin/*` | Check ADMIN role, last-admin protection |

## Related Documents

- [database-troubleshooting.md](./database-troubleshooting.md)
- [authentication-troubleshooting.md](./authentication-troubleshooting.md)
- [document-ingestion-troubleshooting.md](./document-ingestion-troubleshooting.md)
- [rag-troubleshooting.md](./rag-troubleshooting.md)
- [streaming-troubleshooting.md](./streaming-troubleshooting.md)
- [incident-management.md](./incident-management.md)

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/` (services and controllers)
- `silo-backend/src/main/resources/application.properties`

---
*End of document. Classification: SUPPORT — common failures.*