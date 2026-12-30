---
title: "Silo Operational Runbook"
document_id: "NERO-10-001"
access_role: "SUPPORT"
tenant_id: "nero"
---

# Silo Operational Runbook

## Purpose and Audience

This document is the entry point to Silo's operational procedures: how to start the system, common failure categories, and where to find detailed troubleshooting.

**Audience:** Support engineers and on-call staff.

**Access role:** SUPPORT. User-facing troubleshooting and operational guidance.

**Note:** Example engineers and incident names are fictional simulations for preparedness.

## Starting the System (Local Development)

1. Start PostgreSQL: `docker compose up -d` (from repository root).
2. Ensure required environment configuration is provided per your team's local setup instructions.
3. Start the backend: `cd silo-backend && ./mvnw spring-boot:run`.
4. Start the frontend: `cd silo-frontend && npm install && npm run dev`.
5. Open `http://localhost:5173` and sign in.

## Daily Checks (Proposed)

| Check | Method |
|---|---|
| Backend reachable | `curl http://localhost:8080/error` |
| Database reachable | Verify database connectivity via backend startup logs or [database-troubleshooting.md](./database-troubleshooting.md) |
| Vector extension | Confirm vector extension initialization succeeds during backend startup |
| Chat smoke test | Sign in and ask a question |

## Where to Find Troubleshooting

| Symptom | Document |
|---|---|
| Database connectivity | [database-troubleshooting.md](./database-troubleshooting.md) |
| Login / JWT issues | [authentication-troubleshooting.md](./authentication-troubleshooting.md) |
| Document upload/ingestion | [document-ingestion-troubleshooting.md](./document-ingestion-troubleshooting.md) |
| Chat / RAG answers | [rag-troubleshooting.md](./rag-troubleshooting.md) |
| Streaming failures | [streaming-troubleshooting.md](./streaming-troubleshooting.md) |
| Common failures | [common-failures.md](./common-failures.md) |
| Incident management | [incident-management.md](./incident-management.md) |
| Escalation | [escalation-matrix.md](./escalation-matrix.md) |

## Do Not

- Do not run destructive database commands (e.g., `DELETE`, `DROP`, `TRUNCATE`, `flyway clean`) as routine troubleshooting.
- Do not edit applied Flyway migrations.
- Do not commit local environment files or secrets.

## Related Documents

- [common-failures.md](./common-failures.md)
- [incident-management.md](./incident-management.md)
- [escalation-matrix.md](./escalation-matrix.md)
- [debugging-workflow.md](../08-engineering-workflows/debugging-workflow.md)

## Source Paths

- `docker-compose.yml`
- `silo-backend/src/main/resources/application.properties`

---
*End of document. Classification: SUPPORT — operational runbook.*