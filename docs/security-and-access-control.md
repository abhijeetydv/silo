[← Back to Silo README](../README.md)

# Security and Access Control

Silo enforces authentication, hierarchical authorization, and operational safeguards across HTTP, service, and database layers.

## 1. JWT Authentication and Session Lifecycle

- **Stateless HS256 Tokens (`JwtService`):** Signed using `JWT_SECRET` (must be `>= 32` bytes), defaulting to 24-hour expiration (`JWT_EXPIRATION_MS=86400000`). Claims include `sub` (email), `role`, `tokenVersion`, and `restricted`.
- **Database-Backed Token Validation (`JwtAuthFilter`):** Loads the persisted `User` on every authenticated request and verifies:
  - `active = true`
  - JWT `tokenVersion` equals `user.getTokenVersion()`
  - JWT `role` matches the user's active persisted role
  - `UserDetailsServiceAutoConfiguration` is excluded in `SiloBackendApplication` so no default in-memory user is created
- **Restricted Sessions & Temporary Passwords:**
  - New accounts and admin password resets generate a `16`-character `SecureRandom` temporary password (`TemporaryPasswordGenerator`) valid for `48` hours (`temp_password_expires_at`).
  - Logging in with `mustChangePassword = true` issues a restricted JWT (`restricted = true`) granting only `ROLE_PASSWORD_CHANGE_REQUIRED` (no normal role or `ROLE_ADMIN`).
  - `JwtAuthFilter` blocks restricted tokens from every endpoint except exact `POST /api/auth/change-password`.
  - Permanent passwords must satisfy `PasswordPolicy` (`8`–`100` characters, uppercase, lowercase, digit, special character, no whitespace).

## 2. Dynamic Roles and Role Hierarchy DAG

Roles and inheritance edges are stored in `roles` and `role_hierarchy` and managed via `/api/admin/roles`:

```mermaid
flowchart TD
    ADMIN["ADMIN"] --> ENGINEERING["ENGINEERING"]
    ADMIN --> PRODUCT["PRODUCT"]
    ADMIN --> SUPPORT["SUPPORT"]

    ENGINEERING --> BACKEND["BACKEND"]
    ENGINEERING --> FRONTEND["FRONTEND"]
    ENGINEERING --> DEVOPS["DEVOPS"]
    ENGINEERING --> SECURITY["SECURITY"]

    BACKEND --> INTERN["INTERN"]
    FRONTEND --> INTERN
    DEVOPS --> INTERN
    SECURITY --> INTERN
    PRODUCT --> INTERN
    SUPPORT --> INTERN
```

- **Inheritance Semantics:** `Parent -> Child` means `Parent` inherits read access to documents tagged with `Child` (transitively via BFS in `RoleHierarchyService.getAccessibleRoleNames`).
- **Cycle Prevention & Concurrency:** Edge creation acquires PostgreSQL advisory lock `918273645L`, rejects self-loops and cycles, and invalidates `closureCache` via `TransactionSynchronizationManager` after commit.
- **Admin Separation:** `is_admin = true` grants access to `/api/admin/**`, `POST /api/docs/upload`, and `DELETE /api/docs/**`, but does **not** bypass document visibility—administrators only retrieve documents within their own role DAG closure.

## 3. Retrieval-Time Authorization

- Every `vector_store` chunk carries a single `role` metadata field set at ingestion time.
- `ChatService.retrieveAuthorizedChunks` filters `pgvector` with `role IN (<accessibleRoles>)` before any chunk reaches `formatContext()` or Gemini.
- `DocumentController` (`GET /api/docs`, `GET /api/docs/chunks/{chunkId}`) likewise enforces `roleHierarchyService.getAccessibleRoleNames` / `canAccess`.
- Because unauthorized chunks are excluded by the vector query filter before prompt assembly and citation construction, Silo does not return restricted content, filenames, or metadata to unauthorized callers, and both absent and unauthorized topics collapse into `INSUFFICIENT_INFORMATION` in chat responses rather than returning a separate restricted-document signal.

## 4. Immutable Showcase Data

`V6__protected_showcase_data.sql` adds `is_immutable BOOLEAN NOT NULL DEFAULT false` to `users`, `roles`, `role_hierarchy`, `documents`, and `conversations`.

- Service-layer guards reject mutations/deletions of immutable records (and associated vectors or conversation messages) with HTTP `403 Forbidden`.
- When `SHOWCASE_CLEANUP_ENABLED=true`, `ShowcaseCleanupService` (`InitializingBean`) acquires advisory lock `918273647L` and deletes all `is_immutable = false` records across 7 tables in dependency order on startup before HTTP traffic is accepted.

## 5. Rate Limiting and CORS

Default configuration from `silo-backend/src/main/resources/application.properties`:

```properties
app.cors.allowed-origins=${CORS_ALLOWED_ORIGINS:http://localhost:5173}

silo.rate-limit.enabled=${RATE_LIMIT_ENABLED:true}
silo.rate-limit.login-capacity=${RATE_LIMIT_LOGIN_CAPACITY:10}
silo.rate-limit.login-refill-minutes=${RATE_LIMIT_LOGIN_REFILL_MINUTES:1}
silo.rate-limit.chat-capacity=${RATE_LIMIT_CHAT_CAPACITY:20}
silo.rate-limit.chat-refill-minutes=${RATE_LIMIT_CHAT_REFILL_MINUTES:1}
silo.rate-limit.upload-capacity=${RATE_LIMIT_UPLOAD_CAPACITY:10}
silo.rate-limit.upload-refill-minutes=${RATE_LIMIT_UPLOAD_REFILL_MINUTES:1}
silo.rate-limit.trusted-proxies=${RATE_LIMIT_TRUSTED_PROXIES:}
silo.rate-limit.max-buckets=${RATE_LIMIT_MAX_BUCKETS:10000}
silo.rate-limit.bucket-ttl-minutes=${RATE_LIMIT_BUCKET_TTL_MINUTES:15}
```

- **Rate Limiting (`RateLimitFilter`):** Single-instance in-memory Bucket4j token buckets protect `/api/auth/login`, `/api/chat`, `/api/chat/stream`, and `/api/docs/upload`, bounded by `RATE_LIMIT_MAX_BUCKETS` and `RATE_LIMIT_BUCKET_TTL_MINUTES`. `X-Forwarded-For` is ignored unless the immediate peer IP is listed in `RATE_LIMIT_TRUSTED_PROXIES`.
- **CORS (`SecurityConfig`):** `CORS_ALLOWED_ORIGINS` requires an explicit comma-separated origin allowlist (`*` is rejected at startup). CORS is a browser cross-origin enforcement mechanism—it does **not** restrict non-browser HTTP clients or replace backend authentication/authorization.

## 6. Known Security Limitations

- Prompt-injection framing (`<context>` and `<conversation_history>` tags) is a defense-in-depth control, not a cryptographic guarantee against all model outputs.
- Rate-limit buckets are stored in memory per instance and reset on restart.
- Production error responses suppress stack traces and internal exception messages (`server.error.include-*=never`/`false`).
