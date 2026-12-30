---
title: "Deployment Architecture"
document_id: "NERO-07-005"
access_role: "DEVOPS"
tenant_id: "nero"
---

# Deployment Architecture

## Purpose and Audience

This document describes how Silo is deployed: the current local-development deployment and the proposed production deployment architecture. Production items are proposed, not implemented.

**Audience:** DevOps engineers and architects.

**Access role:** DEVOPS. Deployment architecture.

## Current Deployment (Local Development)

| Component | How it runs |
|---|---|
| PostgreSQL | Docker Compose (`pgvector/pgvector:pg16`) |
| Backend | `./mvnw spring-boot:run` on the host, port 8080 |
| Frontend | `npm run dev` on the host, port 5173 |

No container images are built for the backend or frontend. No orchestrator is used.

## Proposed Production Deployment (Not Implemented)

The following is a proposed architecture. None of it exists in the repository.

```mermaid
flowchart TD
    subgraph Client [Clients]
        U[Employees' browsers]
    end

    subgraph Edge [Edge]
        LB[Load balancer / TLS termination]
    end

    subgraph App [Application tier]
        BE[Silo backend (containerized)]
        FE[Silo frontend (static, CDN)]
    end

    subgraph Data [Data tier]
        DB[(PostgreSQL 16 + pgvector)]
    end

    subgraph Ext [External]
        LLM[Gemini API]
    end

    U -->|HTTPS| LB
    LB -->|HTTP| BE
    U -->|HTTPS| FE
    FE -->|API calls| BE
    BE -->|JDBC| DB
    BE -->|HTTPS| LLM
```

## Proposed Production Components

| Component | Proposed technology | Status |
|---|---|---|
| Backend container | Docker image of `silo-backend` | Not implemented |
| Frontend hosting | Static hosting/CDN of `dist/` | Not implemented |
| Load balancer | TLS termination, CORS for production origin | Not implemented |
| Database | Managed PostgreSQL with pgvector or self-hosted | Not implemented |
| Secrets | Secrets manager (not `.env`) | Not implemented |
| Monitoring | Prometheus/Grafana/alerting | Not implemented |
| Backups | Automated `pg_dump` / PITR | Not implemented |
| CI/CD | Pipeline for build/test/deploy | Not implemented |

## Deployment Considerations

- The backend is stateless (no server-side sessions); it scales horizontally behind a load balancer.
- JWT validation is stateless; no shared session store is required.
- `closureCache` in `RoleHierarchyService` is a process-local `ConcurrentHashMap` with no TTL or distributed invalidation; in a multi-instance deployment, each instance maintains its own cache. Role hierarchy changes only invalidate the local instance's cache, so another instance's `closureCache` can remain stale after a hierarchy change performed by another instance until a local hierarchy write or instance restart.
- `vector_store` embeddings persist in PostgreSQL; scaling reads can use read replicas if needed.
- CORS must be updated from `http://localhost:5173` to the production frontend origin.

## Related Documents

- [infrastructure-overview.md](./infrastructure-overview.md) — Infrastructure overview.
- [docker-and-postgresql.md](./docker-and-postgresql.md) — Docker/PostgreSQL.
- [environment-configuration.md](./environment-configuration.md) — Environment variables.
- [production-operations.md](./production-operations.md) — Production operations (proposed).
- [scaling-considerations.md](./scaling-considerations.md) — Scaling (proposed).
- [system-architecture.md](../02-architecture/system-architecture.md) — System architecture.

## Source Paths

- `docker-compose.yml` (implemented: database only)
- `silo-backend/` (backend, not containerized)
- `silo-frontend/` (frontend, not containerized)

---
*End of document. Classification: DEVOPS — deployment architecture. Production items are proposed, not implemented.*