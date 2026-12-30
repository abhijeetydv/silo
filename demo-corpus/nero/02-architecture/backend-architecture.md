---
title: "Backend Architecture"
document_id: "NERO-02-002"
access_role: "BACKEND"
tenant_id: "nero"
---

# Backend Architecture

## Purpose and Audience

This document describes the Silo backend in depth: controllers, services, repositories, models, security, and configuration. It is written for backend engineers who need to understand, debug, and extend the Spring Boot application.

**Audience:** Backend engineers.

**Access role:** BACKEND. Backend implementation detail.

## Architecture Diagram

```mermaid
flowchart LR
    subgraph HTTP [HTTP layer]
        C[Servlet container / Spring MVC]
    end

    subgraph SEC [Security]
        JAF[JwtAuthFilter<br/>OncePerRequestFilter]
        SC[SecurityContextHolder]
    end

    subgraph CTRL [Controllers]
        AC[AuthController<br/>/api/auth]
        CC[ChatController<br/>/api/chat]
        CNVC[ConversationController<br/>/api/conversations]
        DC[DocumentController<br/>/api/docs]
        AUC[AdminUserController<br/>/api/admin/users]
        ARC[AdminRoleController<br/>/api/admin/roles]
    end

    subgraph SVC [Services]
        AS[AuthService]
        CHS[ChatService]
        CNS[ConversationService]
        DS[DocumentService]
        AUS[AdminUserService]
        RHS[RoleHierarchyService]
        MFP[MarkdownFrontmatterParser]
        MRS[MarkdownRoleSplitter]
        PP[PasswordPolicy]
        TPG[TemporaryPasswordGenerator]
    end

    subgraph REPO [Repositories]
        UR[UserRepository]
        RR[RoleRepository]
        RHR[RoleHierarchyRepository]
        DR[DocumentRepository]
        CR[ConversationRepository]
    end

    subgraph MOD [Models]
        U[User]
        RE[RoleEntity]
        RHE[RoleHierarchyEdge]
        D[DocumentRecord]
        C[Conversation]
        CM[ConversationMessage]
    end

    C --> JAF
    JAF --> SC
    JAF --> UR
    SC --> CTRL
    AC --> AS
    CC --> CHS
    CNVC --> CNS
    DC --> DS
    AUC --> AUS
    ARC --> RHS
    AS --> UR
    AS --> JSV[JwtService]
    CHS --> VS[VectorStore]
    CHS --> UR
    CHS --> RHS
    CHS --> CNS
    DS --> DR
    DS --> UR
    DS --> RHS
    DS --> MFP
    DS --> MRS
    DS --> VS
    AUS --> UR
    AUS --> RHS
    AUS --> TPG
    AUS --> DR
    AUS --> CR
    RHS --> RR
    RHS --> RHR
    RHS --> UR
    RHS --> DR
    UR -.-> U
    RR -.-> RE
    RHR -.-> RHE
    DR -.-> D
    CR -.-> C
    C -.-> CM
```

## Request Lifecycle

1. The servlet container receives an HTTP request.
2. `JwtAuthFilter` (inserted before `UsernamePasswordAuthenticationFilter`) inspects the `Authorization: Bearer` header.
3. If present, `JwtService.parseToken` verifies the HS256 signature and extracts `email`, `role`, `tokenVersion`, `restricted`.
4. The filter loads the `User` row via `UserRepository.findByEmail` and validates: `user.isActive()`, `role.isActive()`, `user.getTokenVersion() == principal.tokenVersion()`, `role.getName().equals(principal.role())`, and `user.isMustChangePassword() == principal.restricted()`.
5. On validation failure, the filter logs nothing and leaves the security context unauthenticated (fail closed). Runtime exceptions are caught and ignored.
6. If `mustChangePassword=true`, the principal is marked `restricted` and granted only `ROLE_PASSWORD_CHANGE_REQUIRED`; all requests except `POST /api/auth/change-password` receive HTTP 403 `{"error":"Password change required"}`.
7. Otherwise, authorities are `ROLE_ADMIN` (if `role.isAdmin()`) plus `ROLE_<role name>` (unless the role name is `ADMIN`).
8. The matched controller handles the request, delegating to a service layer.

## Controllers

| Controller | Base path | Methods | Authorization |
|---|---|---|---|
| `AuthController` | `/api/auth` | `POST /login`, `POST /change-password` | `login` permitAll; `change-password` authenticated |
| `ChatController` | `/api/chat` | `POST` (JSON), `POST /stream` (SSE) | Authenticated (`anyRequest().authenticated()`) |
| `ConversationController` | `/api/conversations` | `GET`, `GET /{id}` | Authenticated; owner-isolated in service |
| `DocumentController` | `/api/docs` | `POST /upload`, `GET`, `GET /chunks/{chunkId}`, `DELETE /{documentId}` | `POST /upload` and `DELETE` require `hasRole("ADMIN")`; `GET` authenticated |
| `AdminUserController` | `/api/admin/users` | `GET`, `GET /{id}`, `POST`, `POST /{id}/reset-password`, `PATCH /{id}/role`, `PATCH /{id}/status`, `DELETE /{id}` | `hasRole("ADMIN")` |
| `AdminRoleController` | `/api/admin/roles` | `GET`, `POST`, `PATCH /{id}`, `DELETE /{id}`, `GET /edges`, `POST /edges`, `DELETE /edges` | `hasRole("ADMIN")` |

Authorization for `/api/admin/**`, `POST /api/docs/upload`, and `DELETE /api/docs/**` is enforced at the servlet level by `SecurityConfig.authorizeHttpRequests`. All other authenticated endpoints rely on service-level checks plus the filter-chain `anyRequest().authenticated()`.

## Services

| Service | Responsibility | Key collaborators |
|---|---|---|
| `AuthService` | Login validation, password change, token version increment | `UserRepository`, `PasswordEncoder`, `JwtService` |
| `ChatService` | RAG Q&A, retrieval, citation verification, streaming, history sanitization | `VectorStore`, `ChatClient`, `UserRepository`, `RoleHierarchyService`, `ConversationService` |
| `ConversationService` | Conversation CRUD, message persistence, title generation | `ConversationRepository`, `UserRepository` |
| `DocumentService` | Upload, dedup, replacement, listing, chunk access, deletion | `DocumentRepository`, `UserRepository`, `RoleHierarchyService`, `MarkdownRoleSplitter`, `MarkdownFrontmatterParser`, `VectorStore`, `JdbcTemplate` |
| `AdminUserService` | Create/reset/update/delete users, advisory locking | `UserRepository`, `RoleHierarchyService`, `PasswordEncoder`, `TemporaryPasswordGenerator`, `DocumentRepository`, `ConversationRepository`, `JdbcTemplate` |
| `RoleHierarchyService` | Role CRUD, DAG edges, cycle prevention, transitive access cache | `RoleRepository`, `RoleHierarchyRepository`, `UserRepository`, `DocumentRepository`, `JdbcTemplate` |
| `MarkdownFrontmatterParser` | YAML frontmatter parsing and validation | `RoleHierarchyService` |
| `MarkdownRoleSplitter` | Section-based splitting, token chunking, metadata tagging | `TokenTextSplitter` (Spring AI) |
| `PasswordPolicy` | Password complexity validation | None (static utility) |
| `TemporaryPasswordGenerator` | Secure random 16-char temporary passwords | `SecureRandom` |

## Models

| Entity | Table | Key fields |
|---|---|---|
| `User` | `users` | `id`, `email` (unique), `name`, `password`, `role` (FK → roles), `token_version`, `active`, `must_change_password`, `temp_password_expires_at`, `created_at`, `updated_at` |
| `RoleEntity` | `roles` | `id`, `name` (unique), `display_name`, `active`, `is_admin`, `created_at`, `updated_at` |
| `RoleHierarchyEdge` | `role_hierarchy` | `parent_role_id` (PK, FK), `child_role_id` (PK, FK), no self-loop check |
| `DocumentRecord` | `documents` | `id` (UUID), `file_name`, `content_hash` (unique, 64), `default_role` (FK → roles), `uploaded_by` (FK → users, nullable, ON DELETE SET NULL), `chunk_count`, `created_at` |
| `Conversation` | `conversations` | `id` (UUID), `user_id` (FK → users, nullable, ON DELETE SET NULL), `title` (120), `created_at`, `updated_at` |
| `ConversationMessage` | `conversation_messages` | `id` (UUID), `conversation_id` (FK), `role` (USER/ASSISTANT), `content` (text), `citations_json`, `insufficient_context`, `status`, `sequence_number`, `created_at` |

## Repositories

| Repository | Custom queries |
|---|---|
| `UserRepository` | `findByEmail`, `findByIdForUpdate` (pessimistic write lock), `findByEmailForUpdate` (pessimistic write lock), `existsByEmail`, `findByRoleIsAdminFalseOrderByIdAsc`, `countByRoleId`, `countByRoleIsAdminTrueAndActiveTrue` |
| `RoleRepository` | `findByNameIgnoreCase`, `existsByNameIgnoreCase`, `findByActiveTrueOrderByIdAsc`, `countByIsAdminTrueAndActiveTrue` |
| `RoleHierarchyRepository` | `findAllByOrderByIdParentRoleIdAscIdChildRoleIdAsc`, `existsByIdParentRoleIdAndIdChildRoleId`, `countByIdParentRoleIdOrIdChildRoleId`, `deleteByIdParentRoleIdAndIdChildRoleId` |
| `DocumentRepository` | `findByDefaultRoleNameInOrderByCreatedAtDesc`, `findByContentHash`, `findByFileName`, `clearUploadedBy` (modifying query) |
| `ConversationRepository` | `findByUserIdOrderByUpdatedAtDesc`, `findByIdAndUserId`, `clearUser` (modifying query) |

## Security Configuration

`SecurityConfig`:
- CSRF disabled, CORS for `http://localhost:5173`, stateless sessions.
- `POST /api/auth/login` permitAll, `/error` permitAll.
- `/api/admin/**` requires `hasRole("ADMIN")`.
- `POST /api/docs/upload` and `DELETE /api/docs/**` require `hasRole("ADMIN")`.
- `anyRequest().authenticated()`.
- Authentication entry point returns HTTP 401.
- `JwtAuthFilter` added before `UsernamePasswordAuthenticationFilter`.
- `PasswordEncoder` bean is `BCryptPasswordEncoder`.

## Configuration (`application.properties`)

| Property | Default | Meaning |
|---|---|---|
| `server.port` | 8080 | Backend HTTP port |
| `spring.datasource.url` | `${SPRING_DATASOURCE_URL}` | JDBC URL (required) |
| `spring.jpa.hibernate.ddl-auto` | validate | Schema validation only |
| `spring.flyway.enabled` | true | Flyway migrations on startup |
| `spring.flyway.clean-disabled` | true | Prevents accidental schema wipe |
| `app.jwt.secret` | `${JWT_SECRET}` (required) | HS256 signing key |
| `app.jwt.expiration-ms` | 86400000 (24h) | JWT expiry |
| `spring.ai.openai.base-url` | `https://generativelanguage.googleapis.com/v1beta/openai` | Gemini OpenAI-compatible endpoint |
| `spring.ai.openai.chat.options.model` | `gemini-2.5-flash` | Chat model |
| `spring.ai.openai.embedding.options.model` | `gemini-embedding-001` | Embedding model |
| `spring.ai.openai.embedding.options.dimensions` | 768 | Vector dimensions |
| `spring.ai.vectorstore.pgvector.index-type` | HNSW | Vector index algorithm |
| `spring.ai.vectorstore.pgvector.distance-type` | COSINE_DISTANCE | Similarity metric |
| `silo.rag.similarity-threshold` | 0.50 | Minimum retrieval similarity |
| `silo.rag.top-k` | 8 | Max chunks per retrieval |

## Exception Handling

Controllers throw `org.springframework.web.server.ResponseStatusException` for business errors, which Spring MVC maps to the appropriate HTTP status. `SecurityConfig` uses `HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)` for authentication entry. There is no global `@ControllerAdvice`; error responses are the default Spring error body or the filter's JSON body (`{"error":"Password change required"}`).

## Concurrency and Locking

- `UserRepository.findByIdForUpdate` and `findByEmailForUpdate` use `LOCK(PESSIMISTIC_WRITE)`.
- `AdminUserService` acquires `pg_advisory_xact_lock(918273646)` for deactivation and deletion.
- `RoleHierarchyService` acquires `pg_advisory_xact_lock(918273645)` for edge add/remove.
- `RoleHierarchyService.closureCache` (ConcurrentHashMap) is invalidated after write transactions commit.

## Related Documents

- [system-architecture.md](./system-architecture.md) — System-wide view.
- [api-reference.md](../03-backend/api-reference.md) — Endpoint reference.
- [authentication-architecture.md](./authentication-architecture.md) — Auth flow.
- [authorization-architecture.md](./authorization-architecture.md) — Access control.
- [role-hierarchy-design.md](./role-hierarchy-design.md) — Role DAG.
- [document-ingestion-pipeline.md](./document-ingestion-pipeline.md) — Ingestion detail.
- [retrieval-and-generation-flow.md](./retrieval-and-generation-flow.md) — RAG flow.
- [conversation-architecture.md](./conversation-architecture.md) — Conversation persistence.
- [error-handling.md](../03-backend/error-handling.md) — Error handling.
- [backend-configuration.md](../03-backend/backend-configuration.md) — Configuration reference.
- [database-architecture.md](./database-architecture.md) — Schema.
- [backend-development-guide.md](../03-backend/backend-development-guide.md) — Development procedures.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/SiloBackendApplication.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/SecurityConfig.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/` (all six controllers)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/` (all services)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/repository/` (all repositories)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/` (all entities)
- `silo-backend/src/main/resources/application.properties`

---
*End of document. Classification: BACKEND — backend implementation.*