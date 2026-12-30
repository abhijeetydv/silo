---
title: "Infrastructure Overview"
document_id: "NERO-07-001"
access_role: "DEVOPS"
tenant_id: "nero"
---

# Infrastructure Overview

## Purpose and Audience

This document describes Silo's infrastructure: what is implemented (local development via Docker Compose) and what is proposed (production deployment). It distinguishes currently implemented infrastructure from proposed production architecture.

**Audience:** DevOps engineers and operators.

**Access role:** DEVOPS. Infrastructure operations.

## Implemented Infrastructure

| Component | Technology | How it runs |
|---|---|---|
| Backend API | Spring Boot (Java 21) | Not containerized; run via `./mvnw spring-boot:run` on port 8080 |
| Frontend | React + Vite | Not containerized; run via `npm run dev` on port 5173 |
| Database | PostgreSQL 16 + pgvector | Docker Compose: `pgvector/pgvector:pg16`, container `silo-postgres`, port 5432 |
| Configuration | `.env` | Repository root, gitignored; loaded by `spring.config.import` |

`docker-compose.yml` defines only the `postgres` service:

```yaml
services:
  postgres:
    image: pgvector/pgvector:pg16
    container_name: silo-postgres
    environment:
      POSTGRES_DB: ${POSTGRES_DB}
      POSTGRES_USER: ${POSTGRES_USER}
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD}
    ports:
      - "5432:5432"
    volumes:
      - ./docker/init-dbs.sql:/docker-entrypoint-initdb.d/init-dbs.sql:ro
```

`docker/init-dbs.sql` contains `CREATE DATABASE silo_test_db;`.

## What Is Not Implemented

| Item | Status | Notes |
|---|---|---|
| Backend Docker image | Not implemented | No `Dockerfile` for `silo-backend` |
| Frontend Docker image | Not implemented | No `Dockerfile` for `silo-frontend` |
| Production deployment | Not implemented | No orchestration (Kubernetes, ECS, etc.) |
| TLS/HTTPS | Not implemented | HTTP only in configuration |
| Load balancer | Not implemented | Single instance assumed |
| Managed PostgreSQL | Not implemented | Self-hosted pgvector via Docker |
| Monitoring stack | Not implemented | No Prometheus/Grafana/alerting |
| Automated backups | Not implemented | Manual `pg_dump` recommended |
| CI/CD pipeline | Not implemented | No pipeline configuration in repository |
| Secrets manager | Not implemented | Secrets via `.env` |

## Network Topology (Development)

```
Browser (localhost:5173)
    |
    +-- HTTP --> Backend (localhost:8080)
    |
Backend (localhost:8080)
    |
    +-- JDBC --> PostgreSQL (localhost:5432)
    |
    +-- HTTPS --> Gemini API (external)
```

CORS is configured for `http://localhost:5173` only.

## Related Documents

- [local-development-environment.md](./local-development-environment.md) — Dev environment setup.
- [docker-and-postgresql.md](./docker-and-postgresql.md) — Docker/PostgreSQL detail.
- [environment-configuration.md](./environment-configuration.md) — Environment variables.
- [deployment-architecture.md](./deployment-architecture.md) — Proposed production deployment.
- [production-operations.md](./production-operations.md) — Production operations (proposed).
- [backup-and-recovery.md](./backup-and-recovery.md) — Backup procedures.
- [monitoring-and-health-checks.md](./monitoring-and-health-checks.md) — Monitoring (proposed).
- [scaling-considerations.md](./scaling-considerations.md) — Scaling (proposed).

## Source Paths

- `docker-compose.yml`
- `docker/init-dbs.sql`
- `.env` (repository root, gitignored)
- `silo-backend/src/main/resources/application.properties`

---
*End of document. Classification: DEVOPS — infrastructure overview. Production items are proposed, not implemented.*