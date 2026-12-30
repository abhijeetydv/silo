---
title: "Scaling Considerations"
document_id: "NERO-07-009"
access_role: "DEVOPS"
tenant_id: "nero"
---

# Scaling Considerations

## Purpose and Audience

This document describes how Silo's architecture scales and its current scaling limits. All scaling discussion is analytical; no production deployment exists.

**Audience:** DevOps engineers and architects.

**Access role:** DEVOPS. Scaling analysis.

## Stateless Backend

The backend is stateless (no HTTP sessions; JWTs are self-contained). Multiple backend instances can run behind a load balancer, provided they share:
- The same `JWT_SECRET`.
- The same PostgreSQL database.
- The same `silo.rag.similarity-threshold` and `top-k`.

## Role Hierarchy Cache

`RoleHierarchyService.closureCache` is a process-local `ConcurrentHashMap` with no TTL or distributed invalidation. In a multi-instance deployment:
- Each instance caches independently.
- Write transactions invalidate only the local instance's cache after commit.
- There is no cross-instance cache invalidation or expiration; another instance's `closureCache` can remain stale after a hierarchy change performed elsewhere until a local hierarchy write or instance restart.

## Vector Store

- `vector_store` lives in PostgreSQL; read scaling can use read replicas.
- HNSW index is approximate; recall degrades slightly with very large datasets but remains bounded.
- Embedding generation calls the Gemini API; rate limits (HTTP 429) affect ingestion throughput.

## Chat

- Streaming via `SseEmitter` holds one connection per active chat.
- `STREAM_TIMEOUT_MS = 120000`.
- LLM latency dominates response time; no caching of LLM responses is implemented.

## Current Limits

| Component | Limit | Basis |
|---|---|---|
| Backend instances | 1 (no container image) | Not containerized |
| Frontend instances | 1 (dev server) | Vite dev server |
| Database | Single PostgreSQL | Docker Compose, no read replicas |
| History | 6 messages / 4500 chars | `ChatService.sanitizeHistory` |
| Top-k | 8 chunks | `silo.rag.top-k` |

## Related Documents

- [infrastructure-overview.md](./infrastructure-overview.md) — Infrastructure overview.
- [deployment-architecture.md](./deployment-architecture.md) — Deployment architecture (proposed).
- [production-operations.md](./production-operations.md) — Production operations (proposed).
- [system-architecture.md](../02-architecture/system-architecture.md) — System architecture.
- [rag-architecture.md](../02-architecture/rag-architecture.md) — RAG architecture.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java` (closureCache)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java` (STREAM_TIMEOUT_MS, sanitizeHistory)
- `silo-backend/src/main/resources/application.properties` (silo.rag.*)

---
*End of document. Classification: DEVOPS — scaling considerations.*