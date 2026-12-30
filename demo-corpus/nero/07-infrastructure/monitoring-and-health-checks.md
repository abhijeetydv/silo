---
title: "Monitoring and Health Checks"
document_id: "NERO-07-008"
access_role: "DEVOPS"
tenant_id: "nero"
---

# Monitoring and Health Checks

## Purpose and Audience

This document describes monitoring and health-check capabilities for Silo. Monitoring is proposed, not implemented.

**Audience:** DevOps engineers and on-call staff.

**Access role:** DEVOPS. Monitoring operations.

## Status

No monitoring stack (Prometheus, Grafana, alerting) is configured. `spring-boot-starter-actuator` is not in `silo-backend/pom.xml`, so `/actuator/health` and other Actuator health endpoints are not exposed unless added.

## Available Health Signals

| Signal | Source | Notes |
|---|---|---|
| Application startup | Backend logs | Flyway migrations + schema validation must succeed |
| Database connectivity | Backend logs / JDBC | Failure prevents startup |
| SQL logging | `spring.jpa.show-sql=true` | Logs queries; consider disabling in production |
| SSE stream errors | `ChatService` | Emits `error` event on generation failure |
| Test DB guard | `TestProfileDatabaseGuard` | Aborts tests targeting `silo_db` |

## Proposed Monitoring

| Metric | Purpose | Status |
|---|---|---|
| Backend uptime | Service availability | Not implemented |
| Database connection pool | Connection health | Not implemented |
| Vector store chunk count | Ingestion health | Can be queried via SQL |
| Chat latency | RAG responsiveness | Not implemented |
| Failed login count | Brute-force detection | Not implemented |
| Role hierarchy changes | Access-control audit | Not implemented |

## Health Check Query

Database connectivity can be verified with:

```sql
SELECT 1;
SELECT current_database();
SELECT extname FROM pg_extension WHERE extname = 'vector';
```

## Related Documents

- [infrastructure-overview.md](./infrastructure-overview.md) — Infrastructure overview.
- [docker-and-postgresql.md](./docker-and-postgresql.md) — Docker/PostgreSQL.
- [production-operations.md](./production-operations.md) — Production operations (proposed).
- [operational-runbook.md](../10-operations/operational-runbook.md) — Operational runbook.
- [common-failures.md](../10-operations/common-failures.md) — Common failures.

## Source Paths

- `silo-backend/src/main/resources/application.properties` (`spring.jpa.show-sql`)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java` (stream error events)

---
*End of document. Classification: DEVOPS — monitoring (proposed).*