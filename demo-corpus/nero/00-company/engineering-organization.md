---
title: "Nero Engineering Organization"
document_id: "NERO-00-002"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Nero Engineering Organization

## Purpose and Audience

This document describes Nero's fictional engineering team structure, service ownership, and how teams relate to Silo's roles and responsibilities. It is intended for engineers who need to understand who owns what within Nero's internal engineering environment.

**Audience:** Nero engineers, team leads, and anyone navigating cross-team ownership.

**Access role:** ENGINEERING. This is cross-team engineering context and is not intended for intern-facing onboarding.

## Fictional Team Structure (Organizational Context)

The team assignments below are fictional organizational details. They justify role-based document access in Silo and are **not** represented in the Silo source code.

| Team (fictional) | Silo role | Owns (fictional) |
|---|---|---|
| Platform Engineering | ENGINEERING | Silo architecture standards, cross-team technical decisions, this documentation corpus |
| Backend Platform | BACKEND | `silo-backend` Spring Boot application, APIs, RAG pipeline, persistence |
| Frontend Platform | FRONTEND | `silo-frontend` React application, UI components, API client |
| DevOps & SRE | DEVOPS | Docker Compose, PostgreSQL/pgvector, deployment, monitoring, backups |
| Product Security | SECURITY | JWT design, authorization policy, threat modelling, security incidents |
| Product Management | PRODUCT | Silo product requirements, roadmap, limitations, user personas |
| Support Engineering | SUPPORT | User-facing troubleshooting, incident escalation, runbooks |
| Administrative Operations | ADMIN | Account provisioning, role management, admin operations |

## Service Ownership

| Service | Owning team (fictional) | Primary contact |
|---|---|---|
| silo-backend (Spring Boot) | Backend Platform | Backend on-call |
| silo-frontend (React Vite) | Frontend Platform | Frontend on-call |
| silo-postgres (PostgreSQL 16 + pgvector) | DevOps & SRE | DevOps on-call |
| Silo documentation corpus | Platform Engineering | Engineering docs lead |

## How Silo Roles Map to Teams

Silo's access-control roles correspond to the fictional departments above. A user's role in Silo determines which documents they can retrieve and which administrative actions they can perform:

- **INTERN** — onboarding staff; reads introductory documentation only.
- **ENGINEERING** — platform engineering; reads cross-team architecture and standards.
- **BACKEND** — backend engineers; reads backend implementation documents.
- **FRONTEND** — frontend engineers; reads frontend implementation documents.
- **DEVOPS** — infrastructure engineers; reads infrastructure and operations documents.
- **SECURITY** — security engineers; reads authentication, authorization, and threat-model documents.
- **PRODUCT** — product managers; reads product requirements and roadmap documents.
- **SUPPORT** — support engineers; reads troubleshooting and escalation documents.
- **ADMIN** — administrative staff; manages accounts and roles.

See [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) for how role edges grant inherited document access.

## Engineering Culture and Principles

Nero's engineering principles are documented in [engineering-principles.md](./engineering-principles.md). Relevant cultural touchpoints:

- Decisions are recorded as Architecture Decision Records (ADRs). See [architecture-decision-records.md](../02-architecture/architecture-decision-records.md).
- Code changes go through pull request review. See [pull-request-process.md](../08-engineering-workflows/pull-request-process.md).
- Database schema changes use Flyway migrations. See [migration-history.md](../05-database/migration-history.md).
- Incidents are managed through the operational runbook. See [operational-runbook.md](../10-operations/operational-runbook.md).

## Related Documents

- [internal-glossary.md](./internal-glossary.md) — Terminology used across Nero documentation.
- [engineering-principles.md](./engineering-principles.md) — Nero engineering values.
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) — Role DAG and access rules.
- [architecture-decision-records.md](../02-architecture/architecture-decision-records.md) — Recorded engineering decisions.
- [pull-request-process.md](../08-engineering-workflows/pull-request-process.md) — How changes are reviewed.

## Source Paths

No source code is referenced in this organizational document. Team names and ownership assignments are fictional context.

---
*End of document. Classification: ENGINEERING — cross-team engineering context. Fictional organizational details are not source-code facts.*