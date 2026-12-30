---
title: "ADR-003: Document Access Enforcement at Retrieval Time"
document_id: "NERO-11-003"
access_role: "SECURITY"
tenant_id: "nero"
---

# ADR-003: Document Access Enforcement at Retrieval Time

## Status

**Verified.** The implementation applies role filtering at the vector store before context reaches the LLM, and re-checks authorization on chunk inspection.

## Context

A naive RAG system indexes all documents into a single vector store and lets any authenticated user retrieve any chunk. Silo must prevent cross-role leakage (e.g., an INTERN surfacing ADMIN deployment procedures).

## Decision

Document access is enforced at three points:
1. **Vector retrieval:** `ChatService.retrieveAuthorizedChunks` applies `role IN (accessible roles)` via `VectorStoreDocumentRetriever` before the LLM sees any context.
2. **Document listing:** `DocumentService.listAccessible` returns only documents whose `default_role` is in the caller's accessible set.
3. **Chunk inspection:** `DocumentService.getChunkById` checks `canAccess(callerRole, chunkRole)` and defaults a missing `role` metadata to `"ADMIN"` (most restrictive).

## Consequences

### Positive
- Unauthorized chunks never reach the LLM.
- Citation inspection is IDOR-protected.
- Access is computed from the live role DAG, so access changes take effect immediately (modulo cache).

### Negative
- Enforcement is application-layer, not database row-level security.
- Chunk metadata `role` must be correct at ingestion time; mislabeled chunks are enforced as labeled.

## Related Documents

- [document-access-enforcement.md](../06-security/document-access-enforcement.md)
- [rag-architecture.md](../02-architecture/rag-architecture.md)
- [citation-and-source-integrity.md](../02-architecture/citation-and-source-integrity.md)
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md)

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java` (`retrieveAuthorizedChunks`, `buildRoleFilter`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java` (`listAccessible`, `getChunkById`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`

---
*End of document. Classification: SECURITY — ADR. Verified against implementation.*