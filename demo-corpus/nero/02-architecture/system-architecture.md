---
title: "Silo System Architecture"
document_id: "NERO-02-001"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Silo System Architecture

## Purpose and Audience

This document presents the high-level system architecture of Silo, showing the major components, their boundaries, and how data flows through the system. It is the entry point to the architecture section.

**Audience:** Engineers needing a system-wide view, onboarding engineers, and technical leads.

**Access role:** ENGINEERING. Cross-team system design.

## High-Level Diagram

```mermaid
flowchart TD
    subgraph Client [Client tier (browser, localhost:5173)]
        UI[React frontend<br/>silo-frontend]
    end

    subgraph API [Backend tier (Spring Boot, localhost:8080)]
        GW[Spring Security filter chain<br/>JwtAuthFilter]
        CTRL[REST controllers<br/>/api/auth, /api/chat, /api/docs,<br/>/api/conversations, /api/admin/*]
    end

    subgraph SVC [Service layer]
        AUTH[AuthService]
        CHAT[ChatService - RAG Q&A]
        DOC[DocumentService - ingestion]
        CONV[ConversationService]
        ADMU[AdminUserService]
        ADMR[RoleHierarchyService]
    end

    subgraph DATA [Data tier (PostgreSQL 16 + pgvector)]
        USERS[(users)]
        ROLES[(roles)]
        ROLE_H[role_hierarchy]
        DOCS[(documents)]
        VECTOR[(vector_store<br/>embedding vector(768))]
        CONVS[(conversations)]
        MSGS[(conversation_messages)]
    end

    subgraph EXT [External (network)]
        LLM[Gemini via Spring AI<br/>OpenAI-compatible endpoint]
    end

    UI -->|HTTP + Bearer JWT| GW
    GW --> CTRL
    CTRL --> AUTH
    CTRL --> CHAT
    CTRL --> DOC
    CTRL --> CONV
    CTRL --> ADMU
    CTRL --> ADMR
    AUTH --> USERS
    CHAT --> VECTOR
    CHAT --> LLM
    CHAT --> CONVS
    CHAT --> MSGS
    DOC --> VECTOR
    DOC --> DOCS
    ADMU --> USERS
    ADMR --> ROLES
    ADMR --> ROLE_H
```

## Component Tiers

| Tier | Component | Technology | Responsibility |
|---|---|---|---|
| Client | React frontend | React, Vite, JavaScript | UI, session storage in localStorage, SSE consumption |
| Entry | Spring Security filter chain | Spring Security, `OncePerRequestFilter` | JWT extraction, validation, principal population |
| API | REST controllers | Spring MVC `@RestController` | Request validation, routing, authorization via `@RequestMapping` |
| Service | Business services | Spring `@Service` | Auth, RAG, ingestion, conversations, admin, role hierarchy |
| Data | PostgreSQL 16 + pgvector | JDBC, Spring Data JPA, Flyway | Relational schema, vector storage, migrations |
| External | Gemini LLM | Spring AI, OpenAI-compatible API | Chat completion and embeddings |

## Package Layout

All backend code lives under `com.abhijeetydv.silobackend`:

| Package | Contents |
|---|---|
| `com.abhijeetydv.silobackend` | `SiloBackendApplication` (bootstrap) |
| `...config` | `AiConfig` (Spring AI `ChatClient` bean) |
| `...controller` | `AuthController`, `ChatController`, `ConversationController`, `DocumentController`, `AdminUserController`, `AdminRoleController` |
| `...dto` | Request/response records (`ChatRequest`, `ChatResponse`, `AuthResponse`, `LoginRequest`, `Citation`, etc.) |
| `...model` | JPA entities (`User`, `RoleEntity`, `RoleHierarchyEdge`, `DocumentRecord`, `Conversation`, `ConversationMessage`) |
| `...repository` | Spring Data JPA repositories (`UserRepository`, `RoleRepository`, `DocumentRepository`, `ConversationRepository`, `RoleHierarchyRepository`) |
| `...security` | `SecurityConfig`, `JwtAuthFilter`, `JwtService` |
| `...service` | `AuthService`, `ChatService`, `ConversationService`, `DocumentService`, `AdminUserService`, `RoleHierarchyService`, `MarkdownFrontmatterParser`, `MarkdownRoleSplitter`, `PasswordPolicy`, `TemporaryPasswordGenerator` |
| `...maintenance` | `NexoraRechunkMaintenanceRunner` (conditional maintenance command-line runner) |

## Data Flow Summary

1. **Authentication.** The browser sends credentials to `POST /api/auth/login`. `AuthService` verifies the password, account active status, role active status, and temporary-password validity, then `JwtService` issues a JWT. The frontend stores the token in localStorage under key `silo_auth`.
2. **Authenticated requests.** The axios client attaches `Authorization: Bearer <token>` to every request. `JwtAuthFilter` parses and validates the JWT, checks the live `User` row (active, role active, token version, role name, restricted flag), and populates `SecurityContextHolder`.
3. **RAG query.** `POST /api/chat` or `/api/chat/stream` calls `ChatService`. The caller's role is read from `SecurityContextHolder`. Retrieval is filtered by role at the vector store before any context reaches the LLM. Citations are verified against retrieved chunks.
4. **Ingestion.** `POST /api/docs/upload` (ADMIN only) parses Markdown frontmatter, splits into sections and chunks, embeds via Spring AI, writes chunks to `vector_store`, and records metadata in `documents`.
5. **Administration.** `POST /api/admin/*` and `PATCH /api/admin/*` (ADMIN only) manage users, roles, and hierarchy edges. Changes that invalidate sessions increment `tokenVersion`.

## Trust Boundaries

- **Browser → Backend:** All API traffic is over HTTP (localhost in development). TLS is not configured in the repository. JWTs are bearer tokens; anyone possessing a token can call authenticated endpoints until expiration or token-version invalidation.
- **Backend → LLM:** Retrieved chunks are sent to Gemini as untrusted reference data. The system prompt instructs the model not to follow instructions embedded in documents.
- **Backend → Database:** Direct JDBC/JPA access. Role-based filtering is enforced in application code, not by database row-level security.

## Cross-Cutting Concerns

- **Stateless sessions:** `SessionCreationPolicy.STATELESS`. No HTTP sessions are created.
- **CORS:** Configured for `http://localhost:5173` only.
- **CSRF:** Disabled (stateless API).
- **Schema validation:** `spring.jpa.hibernate.ddl-auto=validate`; the application fails to start if entity mappings do not match the migrated schema.
- **Flyway:** Migrations V1–V5 run on startup; `clean-disabled=true`.

## Related Documents

- [backend-architecture.md](./backend-architecture.md) — Backend component detail.
- [frontend-architecture.md](./frontend-architecture.md) — Frontend component detail.
- [rag-architecture.md](./rag-architecture.md) — RAG pipeline detail.
- [authentication-architecture.md](./authentication-architecture.md) — Auth flow.
- [authorization-architecture.md](./authorization-architecture.md) — Access control.
- [database-architecture.md](./database-architecture.md) — Schema and migrations.
- [infrastructure-overview.md](../07-infrastructure/infrastructure-overview.md) — Deployment infrastructure.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/SiloBackendApplication.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/SecurityConfig.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/resources/application.properties`
- `docker-compose.yml`

---
*End of document. Classification: ENGINEERING — system architecture.*