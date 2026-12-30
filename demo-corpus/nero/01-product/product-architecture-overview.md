---
title: "Silo Product Architecture Overview"
document_id: "NERO-01-006"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Silo Product Architecture Overview

## Purpose and Audience

This document explains Silo's architecture from a product perspective: how the system is organized, what the major components are, and how they work together to deliver role-isolated documentation retrieval.

**Audience:** Product managers, engineers, and technical leads.

**Access role:** ENGINEERING. Cross-team product architecture.

## Product Architecture Summary

Silo is a three-part system: a React frontend, a Spring Boot backend, and a PostgreSQL/pgvector database. The core product flow is:

1. An admin uploads a Markdown document.
2. The backend chunks, embeds, and stores it in the vector store, tagged with an access role.
3. A user asks a question.
4. The backend retrieves only chunks the user's role can access (role filter at the vector store).
5. The LLM generates an answer from the authorized chunks, with verified citations.

## Major Components and Product Responsibilities

| Component | Product responsibility |
|---|---|
| React frontend | User interface: login, chat, knowledge base, admin panels |
| Spring Boot backend | API, authentication, authorization, RAG pipeline, ingestion |
| PostgreSQL + pgvector | Relational data (users, roles, conversations) and vector store (chunks) |
| Gemini LLM (external) | Answer generation and embeddings |

## Role Isolation as a Product Feature

The defining product characteristic of Silo is role-isolated access: two users asking the same question may receive different answers because their roles authorize different documents. This is enforced at retrieval time, not by post-filtering the LLM's output.

## Implemented vs Proposed

Implemented:
- Markdown ingestion, role-tagged chunking, pgvector storage.
- Role-filtered retrieval and LLM generation with citations.
- Streaming chat via SSE.
- Persistent, owner-isolated conversations.
- Admin user and role management with a DAG hierarchy.

Proposed (not implemented — see [product-roadmap.md](./product-roadmap.md)):
- PDF ingestion, external source sync, multi-tenant workspaces, document versioning, monitoring, automated backups.

## Related Documents

- [silo-product-overview.md](./silo-product-overview.md) — What Silo is.
- [product-requirements.md](./product-requirements.md) — Requirements.
- [system-architecture.md](../02-architecture/system-architecture.md) — System architecture.
- [rag-architecture.md](../02-architecture/rag-architecture.md) — RAG pipeline.
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) — Role DAG.

## Source Paths

- `silo-frontend/src/` — frontend
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/` — backend
- `silo-backend/src/main/resources/db/migration/` — database migrations

---
*End of document. Classification: ENGINEERING — product architecture.*