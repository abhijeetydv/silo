---
title: "Silo Product Overview"
document_id: "NERO-01-001"
access_role: "INTERN"
tenant_id: "nero"
---

# Silo Product Overview

## Purpose and Audience

This document explains what Silo is, what problems it solves, who uses it, and how it fits into Nero's internal engineering environment. It separates implemented functionality from proposed future functionality.

**Audience:** All Nero employees, particularly new hires evaluating whether Silo can answer their questions.

**Access role:** INTERN. This is general product information suitable for onboarding.

## What Silo Is

Silo is Nero's internal engineering documentation and knowledge assistant. It is a full-stack web application that lets employees ask natural-language questions about authorized engineering documentation and receive answers backed by verifiable citations.

Silo is an internal product developed and operated by Nero. It is not a general-purpose chatbot and is not available outside Nero.

## What Problems Silo Solves

Before Silo, Nero's engineering documentation lived in scattered wikis, runbooks, and repository READMEs with inconsistent access controls. Two concrete problems motivated Silo:

1. **Discovery.** Employees could not reliably find documentation relevant to their team or system.
2. **Access control.** A naive RAG system that indexes all documents into a single vector store risks surfacing restricted content (for example, production deployment procedures or database reset instructions) to unauthorized roles such as interns.

Silo addresses both problems by ingesting Markdown documents into a role-tagged vector store and filtering retrieval at query time so only chunks authorized for the caller's role reach the language model.

## Implemented Functionality

The following capabilities are implemented in the current Silo codebase and are safe to describe as product features:

| Capability | Description | Implementation |
|---|---|---|
| Authentication | Email/password login with stateless HS256 JWT; role and token version embedded in token | `AuthController`, `AuthService`, `JwtService`, `JwtAuthFilter` |
| Role-based document access | Documents are tagged with an access role; retrieval is filtered by the caller's role via the role DAG | `DocumentService`, `RoleHierarchyService`, `ChatService.retrieveAuthorizedChunks` |
| Markdown ingestion | `.md` files are parsed for YAML frontmatter, section-split, token-chunked, embedded, and stored in pgvector | `DocumentController.upload`, `DocumentService`, `MarkdownRoleSplitter`, `MarkdownFrontmatterParser` |
| Document listing and deletion | Authenticated users list documents their role can access; admins can delete documents and their chunks | `DocumentController.list`, `DocumentController.delete` |
| RAG question answering | Authenticated users ask questions; retrieved chunks are filtered by role before being sent to the LLM; structured citations returned | `ChatController`, `ChatService` |
| Streaming chat | Server-sent events stream the assistant's answer token by token; a metadata trailer carries citation chunk IDs | `ChatController.chatStream`, `ChatService.streamAsk` |
| Conversation persistence | Conversations and messages are persisted per user; history is scoped to the conversation owner | `ConversationController`, `ConversationService`, `conversations` / `conversation_messages` tables |
| Citation inspection | Users can open a citation drawer to view the exact source chunk text; access is re-checked by role | `DocumentController.getChunk`, `CitationDrawer` |
| User administration | Admins create users, reset passwords, activate/deactivate, change roles, and delete accounts | `AdminUserController`, `AdminUserService` |
| Role and hierarchy administration | Admins create roles, set administrative authority and active status, and manage role DAG edges | `AdminRoleController`, `RoleHierarchyService` |
| Temporary password lifecycle | New users and password-reset targets receive a 48-hour temporary password and must change it on first login | `AdminUserService.createUser`, `resetPassword`, `TemporaryPasswordGenerator` |

## Proposed Functionality (Not Implemented)

The following items appear in existing project documentation (`docs/PRD.md`, `docs/TRD.md`, `docs/ROADMAP.md`) but are **not** implemented in the current codebase. They are listed here so engineers do not mistake proposals for shipped features:

- **PDF document ingestion.** The PRD mentions PDF support. The implementation accepts `.md` files only. `DocumentController.upload` rejects any file whose name does not end in `.md`.
- **Inline section-level role tagging.** The PRD and TRD describe `<!-- role: INTERN|BACKEND|ADMIN -->` markers inside Markdown bodies. The implementation uses YAML frontmatter `access_role` only; there is no inline tag parser.
- **User self-registration.** The TRD describes a `POST /api/auth/register` endpoint. No such endpoint exists. Users are created only by admins through `POST /api/admin/users`.
- **Per-section role tags overriding default role within a document.** Not implemented; each document has one effective role.
- **Non-streaming structured JSON as the default chat mode.** The TRD prioritizes structured JSON over SSE streaming. The implementation includes streaming via `/api/chat/stream`, and the non-streaming `/api/chat` endpoint maps to the same `ChatResponse` record.
- **Multi-tenant organization workspaces.** The PRD lists this as non-goal. Silo is single-tenant (`tenant_id` exists in frontmatter metadata but is not used to enforce data isolation).

## Who Uses Silo

| Persona (fictional) | Silo role | Typical use |
|---|---|---|
| New hire / intern | INTERN | Onboarding guides, local setup, coding conventions |
| Backend engineer | BACKEND | Internal API specs, service architecture, debugging steps |
| Frontend engineer | FRONTEND | Component conventions, API integration, UI patterns |
| DevOps engineer | DEVOPS | Deployment runbooks, PostgreSQL operations, monitoring |
| Security engineer | SECURITY | Authentication design, threat models, access-control policy |
| Product manager | PRODUCT | Product requirements, roadmap, limitations |
| Support engineer | SUPPORT | Troubleshooting procedures, escalation guidance |
| Administrator | ADMIN | Account provisioning, role management |

These personas are fictional organizational context used for role-isolation demonstrations.

## Product Boundaries

- Silo answers only from documentation it has ingested and that the caller is authorized to read. It does not browse external sites, Confluence, Notion, Slack, or other sources.
- Silo does not answer questions outside the scope of authorized documentation, even if the question is a general technical concept. It may explain general concepts only when retrieved context establishes company relevance (see [retrieval-and-generation-flow.md](../02-architecture/retrieval-and-generation-flow.md)).
- Silo does not execute actions on production systems. It is read-only with respect to engineering systems; it can only read and manage its own documents, users, roles, and conversations.

## Related Documents

- [product-requirements.md](./product-requirements.md) — Detailed functional and non-functional requirements.
- [user-personas-and-workflows.md](./user-personas-and-workflows.md) — How different users interact with Silo.
- [product-limitations.md](./product-limitations.md) — What Silo deliberately cannot do.
- [product-roadmap.md](./product-roadmap.md) — Implemented vs proposed functionality timeline.
- [rag-architecture.md](../02-architecture/rag-architecture.md) — How retrieval and generation work.
- [company-overview.md](../00-company/company-overview.md) — Nero company identity.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/SiloBackendApplication.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/`
- `silo-frontend/src/App.jsx`
- `silo-frontend/src/components/`
- `docs/PRD.md`, `docs/TRD.md`, `docs/ROADMAP.md` (existing project documentation, contains discrepancies noted above)

---
*End of document. Classification: INTERN — general product information.*