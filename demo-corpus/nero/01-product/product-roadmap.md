---
title: "Silo Product Roadmap"
document_id: "NERO-01-005"
access_role: "PRODUCT"
tenant_id: "nero"
---

# Silo Product Roadmap

## Purpose and Audience

This document maps Silo's functionality to a timeline, distinguishing what is implemented from what is proposed. It helps product and engineering stakeholders plan future work.

**Audience:** Product managers and engineering leads.

**Access role:** PRODUCT. Roadmap and priorities.

## Implementation Status by Milestone

| Milestone | Capability | Status | Evidence |
|---|---|---|---|
| M1: Scaffold & environment | Spring Boot backend, React frontend, Docker Compose PostgreSQL, `.env` configuration | Implemented | `docker-compose.yml`, `silo-backend`, `silo-frontend` |
| M2: Domain model & entities | Users, roles, documents, conversations, messages as JPA entities | Implemented | `model/` package, `V1__baseline.sql`–`V5__temporary_passwords.sql` |
| M3: JWT authentication | Stateless login, JWT issuance/validation, security filter chain | Implemented | `AuthController`, `JwtService`, `JwtAuthFilter`, `SecurityConfig` |
| M4: Vector store & AI config | pgvector, Spring AI `ChatClient`, Gemini chat and embedding | Implemented | `AiConfig`, `application.properties`, `vector_store` table |
| M5: Document ingestion | Markdown upload, frontmatter parsing, section splitting, token chunking, embedding | Implemented | `DocumentController`, `DocumentService`, `MarkdownRoleSplitter`, `MarkdownFrontmatterParser` |
| M6: RAG Q&A & citations | Role-filtered retrieval, LLM generation, structured citations, chunk inspection | Implemented | `ChatController`, `ChatService`, `GET /api/docs/chunks/{chunkId}` |
| M7: React frontend | Login, chat UI, citation chips, document management, admin panels | Implemented | `silo-frontend/src/` |
| M8: User & role administration | Admin user lifecycle, role management, hierarchy DAG, temporary passwords | Implemented | `AdminUserController`, `AdminRoleController`, `AdminUserService`, `RoleHierarchyService` |

## Proposed Future Capabilities

The following capabilities are described in existing project documentation but are not implemented. They are candidate future work, not commitments.

| Capability | Source | Notes |
|---|---|---|
| PDF ingestion | `docs/PRD.md` F2 | Would require a PDF text-extraction library and a chunking strategy for non-Markdown |
| Inline section role tags | `docs/PRD.md` F2, `docs/TRD.md` §5 | Would allow mixed-permission sections within one document |
| User self-registration | `docs/TRD.md` §4 | Would add `POST /api/auth/register`; currently admin-only |
| External source sync | `docs/PRD.md` non-goals | Confluence, Notion, Slack, Google Drive integration |
| Multi-tenant workspaces | `docs/PRD.md` non-goals | `tenant_id` metadata exists but is not enforced |
| Scheduled ingestion | No source document | Would require a cron or event-driven ingestion pipeline |
| Document versioning | No source document | Would archive replaced versions instead of deleting |
| Full-text search | No source document | Would add server-side search beyond filename filtering |
| Monitoring & alerting | No source document | Would add Prometheus/Grafana integration |
| Automated backups | No source document | Would add scheduled pg_dump / point-in-time recovery |

## Roadmap Assumptions

- No dates are committed. This is a status map, not a schedule.
- Proposed capabilities require engineering design, security review, and product prioritization before implementation.
- Any future change to document access or authentication must be evaluated against the role-DAG security model (see [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md)).

## Related Documents

- [silo-product-overview.md](./silo-product-overview.md) — Product scope and implemented features.
- [product-requirements.md](./product-requirements.md) — Requirements traceability with implementation status.
- [product-limitations.md](./product-limitations.md) — What Silo cannot do.
- [architecture-decision-records.md](../02-architecture/architecture-decision-records.md) — Recorded design decisions.

## Source Paths

- `silo-backend/` — backend implementation
- `silo-frontend/` — frontend implementation
- `docker-compose.yml` — infrastructure
- `docs/PRD.md`, `docs/TRD.md`, `docs/ROADMAP.md` — existing project documentation (proposed capabilities source)

---
*End of document. Classification: PRODUCT — product roadmap. Proposed items are not implementation commitments.*