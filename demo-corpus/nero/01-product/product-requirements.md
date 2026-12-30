---
title: "Silo Product Requirements"
document_id: "NERO-01-002"
access_role: "PRODUCT"
tenant_id: "nero"
---

# Silo Product Requirements

## Purpose and Audience

This document records Silo's functional and non-functional requirements, distinguishing implemented requirements from proposed ones. It is the authoritative product reference for Silo at Nero.

**Audience:** Product managers, engineering leads, and anyone evaluating Silo's scope.

**Access role:** PRODUCT. Product requirements are product-scoped information.

## Requirement Conventions

Each requirement is marked with one of the following statuses:

- **Implemented** — Verified against the Silo source code.
- **Proposed** — Described in existing project documentation but not implemented.
- **Non-goal** — Explicitly out of scope.

Where an existing project document (`docs/PRD.md`, `docs/TRD.md`) disagrees with the implementation, the implementation is treated as authoritative and the discrepancy is noted.

## Functional Requirements

### Authentication and Account Lifecycle

| ID | Requirement | Status | Evidence |
|---|---|---|---|
| F-01 | Users authenticate with email and password; successful login returns a JWT | Implemented | `POST /api/auth/login`, `AuthController.login`, `AuthService.login` |
| F-02 | JWT carries email, role, tokenVersion, and restricted claims | Implemented | `JwtService.generateToken`, `JwtService.JwtPrincipal` |
| F-03 | Deactivated users cannot log in | Implemented | `AuthService.login` checks `user.isActive()` |
| F-04 | Users with an inactive role cannot log in | Implemented | `AuthService.login` checks `role.isActive()` |
| F-05 | Users with an expired temporary password cannot log in | Implemented | `AuthService.login` checks `tempPasswordExpiresAt` |
| F-06 | Users forced to change their password may only call the change-password endpoint | Implemented | `JwtAuthFilter` restricts restricted sessions to `/api/auth/change-password` |
| F-07 | Changing a password increments tokenVersion, invalidating prior JWTs | Implemented | `AuthService.changePassword` |
| F-08 | New passwords must satisfy complexity policy (8–100 chars, upper/lower/digit/special, no whitespace) | Implemented | `PasswordPolicy.validate`, `ChangePasswordRequest` |
| F-09 | Admins create user accounts with a one-time temporary password valid 48 hours | Implemented | `POST /api/admin/users`, `AdminUserService.createUser` |
| F-10 | Admins reset passwords, issue a new temporary password, and increment tokenVersion | Implemented | `POST /api/admin/users/{id}/reset-password`, `AdminUserService.resetPassword` |
| F-11 | Admins activate/deactivate users; cannot deactivate themselves or the last active admin | Implemented | `PATCH /api/admin/users/{id}/status`, `AdminUserService.updateUserStatus` |
| F-12 | Admins delete users; their documents and conversations are orphaned (foreign key set null), not cascaded | Implemented | `DELETE /api/admin/users/{id}`, `AdminUserService.deleteUser`, `ON DELETE SET NULL` |

### Document Management

| ID | Requirement | Status | Evidence |
|---|---|---|---|
| F-13 | Only Markdown (`.md`) files may be uploaded | Implemented | `DocumentService.upload` rejects non-`.md` |
| F-14 | Duplicate content (SHA-256 match) is rejected | Implemented | `DocumentRepository.findByContentHash` |
| F-15 | YAML frontmatter `access_role` sets the document's effective role; otherwise a `defaultRole` parameter is required | Implemented | `DocumentService.upload`, `MarkdownFrontmatterParser` |
| F-16 | Uploaded documents are section-split, token-chunked, embedded, and stored in pgvector with role metadata | Implemented | `MarkdownRoleSplitter`, `DocumentService.upload`, `vector_store` |
| F-17 | Re-uploading a file with the same name replaces the existing document and its chunks | Implemented | `DocumentService.upload` deletes existing vectors and record before save |
| F-18 | Authenticated users list documents their role can access (transitively via role DAG) | Implemented | `GET /api/docs`, `DocumentService.listAccessible` |
| F-19 | Admins delete documents and their vector chunks | Implemented | `DELETE /api/docs/{documentId}`, `DocumentService.deleteDocument` |
| F-20 | Users can inspect a chunk's full text; access is re-checked against the chunk's role | Implemented | `GET /api/docs/chunks/{chunkId}`, `DocumentService.getChunkById` |

### Role and Access Management

| ID | Requirement | Status | Evidence |
|---|---|---|---|
| F-21 | Roles are persistent database entities with name, display name, active flag, and isAdmin flag | Implemented | `roles` table, `RoleEntity`, `RoleHierarchyService` |
| F-22 | Role names follow `^[A-Z][A-Z0-9_]{1,63}$` | Implemented | `RoleHierarchyService.validateRoleName` |
| F-23 | Role hierarchy is a DAG: edge PARENT → CHILD means PARENT can access CHILD's documents | Implemented | `role_hierarchy` table, `RoleHierarchyService.addEdge` |
| F-24 | Access is inherited transitively through the DAG | Implemented | `RoleHierarchyService.getAccessibleRoleNames` (BFS) |
| F-25 | Cycles are rejected when adding edges | Implemented | `RoleHierarchyService.isReachable` |
| F-26 | Non-admin roles cannot inherit from admin roles | Implemented | `RoleHierarchyService.addEdge` authority check |
| F-27 | `is_admin=true` grants administrative API access but does not bypass document visibility | Implemented | `SecurityConfig` `/api/admin/**` hasRole ADMIN; document access uses role DAG only |
| F-28 | The last active admin role cannot be deactivated or deleted while users or documents depend on it | Implemented | `RoleHierarchyService.ensureRoleSafeToDeactivateOrDelete` |

### RAG Question Answering

| ID | Requirement | Status | Evidence |
|---|---|---|---|
| F-29 | Authenticated users ask questions and receive answers with citations | Implemented | `POST /api/chat`, `ChatService.ask` |
| F-30 | Retrieval is filtered by the caller's role before context reaches the LLM | Implemented | `ChatService.retrieveAuthorizedChunks`, `VectorStoreDocumentRetriever` filter expression |
| F-31 | Empty retrieval results in an abstention response ("I don't have enough information...") | Implemented | `ChatService.ask` empty-retrieval branch |
| F-32 | Citations are verified against actually retrieved chunks; unverifiable citations are dropped | Implemented | `ChatService.buildAuthoritativeCitations` |
| F-33 | Chat supports streaming via server-sent events | Implemented | `POST /api/chat/stream`, `SseEmitter` |
| F-34 | Conversation history (up to 6 messages) is sent with the question for follow-up resolution | Implemented | `ChatRequest.history`, `ChatService.sanitizeHistory` |
| F-35 | Conversations and messages are persisted per user | Implemented | `ConversationService.saveTurn`, `conversation_messages` |

### Not Implemented (Proposed in Existing Docs)

| ID | Requirement | Source document | Status |
|---|---|---|---|
| P-01 | PDF document ingestion | `docs/PRD.md` F2 | Proposed — not implemented; `.md` only |
| P-02 | Inline `<!-- role: -->` section tagging | `docs/PRD.md` F2, `docs/TRD.md` §5 | Proposed — not implemented; frontmatter only |
| P-03 | User self-registration via `/api/auth/register` | `docs/TRD.md` §4 | Proposed — not implemented; admin-only creation |
| P-04 | Default role `ADMIN` when unspecified | `docs/PRD.md` F2 | Proposed — not implemented; `defaultRole` required when frontmatter absent |
| P-05 | Non-streaming structured JSON prioritized over SSE | `docs/PRD.md` §4 non-goal, `docs/TRD.md` §5 | Not implemented as described; streaming is implemented |

## Non-Functional Requirements

| ID | Requirement | Status | Evidence |
|---|---|---|---|
| NF-01 | Stateless sessions; no server-side session storage | Implemented | `SecurityConfig.sessionCreationPolicy(STATELESS)` |
| NF-02 | Vector similarity threshold configurable, default 0.50 | Implemented | `silo.rag.similarity-threshold=0.50`, `ChatService` |
| NF-03 | Top-k retrieval configurable, default 8 | Implemented | `silo.rag.top-k=8` |
| NF-04 | Embedding model Gemini `gemini-embedding-001`, 768 dimensions | Implemented | `application.properties`, `AiConfig` |
| NF-05 | Chat model Gemini `gemini-2.5-flash` (configurable) | Implemented | `application.properties` `GEMINI_CHAT_MODEL` |
| NF-06 | Test suite cannot connect to `silo_db` (database safety guard) | Implemented | `TestProfileDatabaseGuard`, `application-test.properties` |
| NF-07 | CORS restricted to `http://localhost:5173` | Implemented | `SecurityConfig.corsConfigurationSource` |
| NF-08 | BCrypt password hashing | Implemented | `SecurityConfig.passwordEncoder` |

## Related Documents

- [silo-product-overview.md](./silo-product-overview.md) — What Silo is and who uses it.
- [user-personas-and-workflows.md](./user-personas-and-workflows.md) — How users interact with Silo.
- [product-limitations.md](./product-limitations.md) — What Silo cannot do.
- [product-roadmap.md](./product-roadmap.md) — Implemented vs proposed timeline.
- [rag-architecture.md](../02-architecture/rag-architecture.md) — Retrieval and generation design.
- [authentication-architecture.md](../02-architecture/authentication-architecture.md) — Auth design.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/AuthController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AuthService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/SecurityConfig.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/PasswordPolicy.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ConversationService.java`
- `silo-backend/src/main/resources/application.properties`
- `docs/PRD.md`, `docs/TRD.md`, `docs/ROADMAP.md`

---
*End of document. Classification: PRODUCT — product requirements. Verified against implementation; discrepancies with PRD/TRD noted.*