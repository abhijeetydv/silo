---
title: "Document Access Enforcement"
document_id: "NERO-06-004"
access_role: "SECURITY"
tenant_id: "nero"
---

# Document Access Enforcement

## Purpose and Audience

This document describes how Silo ensures that users can only read documents their role is authorized to access: retrieval-time filtering, listing-time filtering, and chunk-inspection-time checks.

**Audience:** Security engineers and backend engineers.

**Access role:** SECURITY. Document access enforcement.

## Enforcement Points

| Point | Mechanism | What it protects |
|---|---|---|
| Vector retrieval | `ChatService.retrieveAuthorizedChunks` | Chunks sent to the LLM |
| Document listing | `DocumentService.listAccessible` | Documents shown in the knowledge base |
| Chunk inspection | `DocumentService.getChunkById` | Full chunk text via citation drawer |

## Retrieval-Time Filtering

1. `getAccessibleRoleNames(callerRole)` → transitive accessible role set (BFS).
2. Empty set → no chunks, no vector query.
3. `Filter.Expression`: `role IN (accessible roles)` or `role = "__NO_ACCESS__"`.
4. `VectorStoreDocumentRetriever` applies the filter during the HNSW cosine search in PostgreSQL.

Unauthorized chunks never leave the vector store and never reach the LLM.

## Listing-Time Filtering

`DocumentService.listAccessible(callerRole)`:
1. Computes accessible roles.
2. `documentRepository.findByDefaultRoleNameInOrderByCreatedAtDesc(accessibleRoles)`.
3. Returns only documents whose `default_role` is accessible.

## Chunk-Inspection-Time Check

`GET /api/docs/chunks/{chunkId}` → `DocumentService.getChunkById`:
1. Reads chunk from `vector_store` by ID.
2. Reads `role` from chunk metadata (defaults to `"ADMIN"` if missing).
3. `canAccess(callerRole, chunkRole)` → 403 if denied.

This is the IDOR guard: a `chunkId` alone is insufficient; role authorization is required.

## Cross-Role Leakage Prevention

The default hierarchy (ADMIN → BACKEND → INTERN) ensures:
- INTERN can only read INTERN documents.
- BACKEND reads BACKEND + INTERN.
- ADMIN reads ADMIN + BACKEND + INTERN (only because explicit edges exist).

An INTERN cannot cause an ADMIN-tagged chunk to be retrieved, regardless of question phrasing, because the role filter is applied server-side before the LLM sees any context.

## Related Documents

- [security-overview.md](./security-overview.md) — Security model.
- [authorization-and-access-control.md](./authorization-and-access-control.md) — Authorization.
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) — Role DAG.
- [citation-authorization.md](./citation-authorization.md) — Citation access validation.
- [rag-architecture.md](../02-architecture/rag-architecture.md) — RAG retrieval.
- [retrieval-and-generation-flow.md](../02-architecture/retrieval-and-generation-flow.md) — Retrieval flow.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java` (`retrieveAuthorizedChunks`, `buildRoleFilter`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java` (`listAccessible`, `getChunkById`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java` (`getAccessibleRoleNames`, `canAccess`)

---
*End of document. Classification: SECURITY — document access enforcement.*