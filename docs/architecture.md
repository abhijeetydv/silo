[← Back to Silo README](../README.md)

# System Architecture

Silo separates a React single-page frontend, a stateless Spring Boot REST/SSE backend, PostgreSQL with `pgvector` for relational and vector storage, and Google Gemini for embeddings and answer synthesis.

## Architecture Diagram

```mermaid
flowchart TD
    UI["React 19 + Vite 6 Frontend (Vercel)"] -->|"HTTPS + Bearer JWT / SSE"| SEC["Spring Security Filter Chain (RateLimitFilter + JwtAuthFilter)"]
    SEC -->|"Authenticated Principal (email, role, tokenVersion)"| CTRL["REST Controllers (/api/auth, /api/chat, /api/conversations, /api/docs, /api/admin)"]
    CTRL -->|"Ask / StreamAsk"| CHAT["ChatService (RAG Orchestration)"]
    CHAT -->|"Resolve Transitive Role Closure"| DAG["RoleHierarchyService (DAG Closure + Cache)"]
    DAG -->|"Roles & Edges"| PG[("PostgreSQL 16 + pgvector")]
    CHAT -->|"VectorStoreDocumentRetriever (role IN accessibleRoles, topK=8, threshold=0.50)"| PG
    CHAT -->|"Sanitized History + Authorized Context Chunks"| AI["Spring AI ChatClient (Gemini 3.5 Flash Lite)"]
    AI -->|"Structured Answer / SSE Token Stream"| CHAT
    CHAT -->|"Verified Citations + Turn Persistence"| CONV["ConversationService"]
    CONV --> PG
```

## Component Responsibilities

### Frontend (`silo-frontend`)

| Component | Responsibility |
|---|---|
| `src/App.jsx` | Public routing (`/`, `/login`), authenticated workspace tabs (`chat`, `docs`, `admin`), and forced `ChangePasswordForm` when `mustChangePassword` is `true` |
| `src/api/client.js` | Axios instance (`VITE_API_URL`), Bearer JWT injection, `401` session handling, `/actuator/health` check, and `fetch` SSE reader (`streamChat`) |
| `src/components/HomePage.jsx` | Public overview page with non-blocking `/actuator/health` warm-up polling |
| `src/components/AuthForm.jsx` | Split demo-accounts panel and sign-in form |
| `src/components/ChatPanel.jsx`, `CitationDrawer.jsx` | Streaming Markdown chat view and source snippet drawer |
| `src/components/DocsPanel.jsx` | Markdown upload and role-filtered Knowledge Base listing |
| `src/components/AdminPanel.jsx`, `AdminUsersPanel.jsx`, `AdminRolesPanel.jsx` | Admin user lifecycle and role-DAG management |

### Backend (`silo-backend`)

| Layer / Package | Key Classes | Responsibility |
|---|---|---|
| **Security** (`security/`) | `JwtService`, `JwtAuthFilter`, `RateLimitFilter`, `SecurityConfig` | Stateless HS256 JWT validation against live user state, restricted-session enforcement, Bucket4j rate limiting, CORS |
| **Controllers** (`controller/`) | `AuthController`, `ChatController`, `ConversationController`, `DocumentController`, `AdminUserController`, `AdminRoleController` | HTTP/SSE endpoints, `@Valid` DTO validation, role guards |
| **RAG & Ingestion** (`service/`) | `ChatService`, `DocumentService`, `MarkdownFrontmatterParser`, `MarkdownRoleSplitter` | Markdown validation, section/token chunking, pre-LLM role filtering, prompt framing, citation verification |
| **Access & Lifecycle** (`service/`) | `RoleHierarchyService`, `AuthService`, `AdminUserService`, `ConversationService`, `TemporaryPasswordGenerator`, `PasswordPolicy` | DAG closure BFS + cache, temporary passwords, account lifecycle, conversation persistence |
| **Showcase Runners** (`service/`) | `ShowcaseProvisioner`, `ShowcaseCleanupService` | Opt-in Nero corpus seeding and startup cleanup of mutable (`is_immutable = false`) records |

## Request Lifecycle (RAG Query)

1. Client sends `POST /api/chat` or `POST /api/chat/stream` with a Bearer JWT, `question`, optional `history`, and optional `conversationId`.
2. `JwtAuthFilter` validates the token signature and database `User` state (`active`, `tokenVersion`, `mustChangePassword`, role); `RateLimitFilter` enforces the caller's chat rate limit.
3. `ChatController` passes the request and authenticated `JwtPrincipal` to `ChatService.ask` or `ChatService.streamAsk`.
4. `ChatService` sanitizes `history`, resolves or creates the conversation, computes the caller's accessible roles via `RoleHierarchyService`, and queries `pgvector` through `VectorStoreDocumentRetriever`.
5. If authorized chunks are found, `ChatService` calls Gemini (`Gemini 3.5 Flash Lite`), verifies returned `chunkId` values against retrieved chunks, persists the turn via `ConversationService`, and returns or streams the response.
