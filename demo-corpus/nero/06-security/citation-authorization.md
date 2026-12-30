---
title: "Citation Authorization"
document_id: "NERO-06-008"
access_role: "SECURITY"
tenant_id: "nero"
---

# Citation Authorization

## Purpose and Audience

This document describes how Silo authorizes access to cited sources: citation generation, verification against retrieved chunks, and role-checked chunk inspection.

**Audience:** Security engineers and backend engineers.

**Access role:** SECURITY. Citation authorization.

## Citation Generation

The LLM proposes citations (`chunkId`, `fileName`, `sectionTitle`, `snippet`). Silo does not trust them blindly.

### Non-streaming

`ChatService.buildAuthoritativeCitations(raw.citations(), retrievedById)`:
- Keeps only citations whose `chunkId` exists in the retrieved set.
- Drops duplicates.
- Enriches `fileName`, `sectionTitle`, and a 200-char verbatim snippet from the source chunk.

### Streaming

The LLM emits `citedChunkIds` in the `<<<SILO_META>>>...<<<END_SILO_META>>>` trailer. `parseStreamingResult` verifies the trailer schema, then `buildAuthoritativeCitations` checks each `chunkId`.

## Citation Inspection (`GET /api/docs/chunks/{chunkId}`)

`DocumentService.getChunkById`:
1. Reads the chunk from `vector_store`.
2. Reads `role` from metadata (defaults to `"ADMIN"` if missing).
3. `canAccess(callerRole, chunkRole)` → HTTP 403 if the caller cannot access the chunk's role.

This is the IDOR guard for citations.

## Authorization Guarantees

| Guarantee | Basis |
|---|---|
| Every cited chunk was retrieved | `buildAuthoritativeCitations` checks `retrievedById` |
| Retrieved chunks are role-filtered | `retrieveAuthorizedChunks` applies `role IN (...)` |
| Chunk inspection requires role authorization | `getChunkById` calls `canAccess` |
| Default missing role is ADMIN (most restrictive) | `getChunkById` defaults to `"ADMIN"` |

## Related Documents

- [security-overview.md](./security-overview.md) — Security model.
- [document-access-enforcement.md](./document-access-enforcement.md) — Document access enforcement.
- [citation-and-source-integrity.md](../02-architecture/citation-and-source-integrity.md) — Citation integrity.
- [chat-api.md](../03-backend/chat-api.md) — Chat endpoint.
- [document-api.md](../03-backend/document-api.md) — Chunk inspection endpoint.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java` (`buildAuthoritativeCitations`, `parseStreamingResult`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java` (`getChunkById`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/DocumentController.java` (`getChunk`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/Citation.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/ChunkDetailResponse.java`

---
*End of document. Classification: SECURITY — citation authorization.*