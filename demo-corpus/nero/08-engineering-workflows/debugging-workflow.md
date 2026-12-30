---
title: "Debugging Workflow"
document_id: "NERO-08-008"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Debugging Workflow

## Purpose and Audience

This document describes general debugging approaches for Silo.

**Audience:** Engineers debugging Silo issues.

**Access role:** ENGINEERING. Debugging procedures.

**Note:** Named debugging scenarios and example engineers are fictional simulations.

## General Steps

1. Reproduce the issue locally (see [local-development-environment.md](../07-infrastructure/local-development-environment.md)).
2. Check backend logs for SQL (`spring.jpa.show-sql=true`) and exceptions.
3. Identify the layer: authentication, authorization, ingestion, retrieval, generation, streaming, or persistence.
4. Consult the relevant troubleshooting document in `10-operations/`.
5. Formulate a hypothesis, test it with a minimal change, and verify.
6. If the issue is in a dependency or configuration, check `.env` and `application.properties`.

## Common Debugging Entry Points

| Symptom | First place to look |
|---|---|
| Login fails | `AuthService.login`, `JwtService`, `.env` `JWT_SECRET` |
| 403 on protected endpoint | `SecurityConfig`, `JwtAuthFilter` role validation |
| Document not in knowledge base | `DocumentService.upload`, role filtering, frontmatter |
| Chat returns insufficient context | `ChatService.retrieveAuthorizedChunks`, role filter, threshold 0.50 |
| Citation missing or 403 | `DocumentService.getChunkById`, `canAccess` |
| Stream fails | `ChatService.streamAsk`, `SseEmitter`, `STREAM_TIMEOUT_MS` |
| User can't be deactivated | `AdminUserService` last-admin protection |

## Related Documents

- [operational-runbook.md](../10-operations/operational-runbook.md)
- [common-failures.md](../10-operations/common-failures.md)
- [database-troubleshooting.md](../10-operations/database-troubleshooting.md)
- [authentication-troubleshooting.md](../10-operations/authentication-troubleshooting.md)
- [document-ingestion-troubleshooting.md](../10-operations/document-ingestion-troubleshooting.md)
- [rag-troubleshooting.md](../10-operations/rag-troubleshooting.md)
- [streaming-troubleshooting.md](../10-operations/streaming-troubleshooting.md)

## Source Paths

- `silo-backend/src/main/resources/application.properties`
- `.env`
- Backend services and controllers under `silo-backend/src/main/java/`

---
*End of document. Classification: ENGINEERING — debugging workflow.*