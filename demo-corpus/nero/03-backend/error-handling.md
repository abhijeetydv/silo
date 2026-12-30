---
title: "Backend Error Handling"
document_id: "NERO-03-009"
access_role: "BACKEND"
tenant_id: "nero"
---

# Backend Error Handling

## Purpose and Audience

This document describes how the Silo backend handles errors: the exception mechanism, HTTP status mapping, security entry points, and service-level failure responses.

**Audience:** Backend engineers debugging API failures.

**Access role:** BACKEND. Backend error handling.

## Exception Mechanism

Silo uses `org.springframework.web.server.ResponseStatusException` for business errors. Controllers and services throw it with an HTTP status and a message string. Spring MVC maps it to the corresponding HTTP response. There is **no** global `@ControllerAdvice` or `@RestControllerAdvice` in the codebase.

## Security-Level Errors

`SecurityConfig` configures:
- `authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))` — unauthenticated access to protected endpoints returns HTTP 401.
- `JwtAuthFilter`: on `Password change required`, writes HTTP 403 with body `{"error":"Password change required"}` and short-circuits the filter chain.
- On JWT validation/lookup failure, the filter leaves the security context unauthenticated (fail closed) and lets the request proceed; it will then hit the authentication entry point if the endpoint requires authentication.

## Controller-Level Error Mapping

Each controller throws `ResponseStatusException` directly:

| Controller | Typical statuses |
|---|---|
| `AuthController` | 401 (invalid credentials, user not found), 403 (deactivated, inactive role, expired temp password), 400 (password policy, same password) |
| `ChatController` | 400 (history too long, invalid history message) |
| `ConversationController` | 404 (conversation not found / not owned) |
| `DocumentController` | 400 (bad file, bad frontmatter, missing defaultRole, zero chunks), 409 (duplicate content), 403 (chunk not authorized) |
| `AdminUserController` | 404 (user not found), 409 (email exists, last admin), 403 (modifying admin account), 400 (self-modification, admin-role assignment) |
| `AdminRoleController` | 404 (role not found), 409 (cycle, duplicate, last admin, dependencies), 400 (bad name, self-loop, admin boundary) |

## Service-Level Failure Scenarios by Area

### Authentication (`AuthService`)

| Scenario | Status | Message |
|---|---|---|
| Unknown email | 401 | Invalid credentials |
| Wrong password | 401 | Invalid credentials |
| Account deactivated | 403 | User account is deactivated |
| Role inactive | 403 | Assigned role is inactive |
| Temp password expired | 403 | Temporary password has expired. Please contact an administrator. |
| Wrong current password | 401 | Current password is incorrect |
| Password policy violation | 400 | Policy-specific message (length, classes, whitespace) |
| Same as current password | 400 | New password must differ from current password |

### Document (`DocumentService`)

| Scenario | Status | Message |
|---|---|---|
| Empty file | 400 | Uploaded file must not be empty |
| Non-.md file | 400 | Only .md files are supported |
| Invalid filename | 400 | Invalid filename |
| Duplicate content | 409 | Document with identical content already exists |
| Unclosed frontmatter | 400 | Unclosed YAML frontmatter |
| Malformed frontmatter | 400 | Malformed YAML frontmatter |
| `allowed_roles` key | 400 | YAML allowed_roles is not supported; use access_role |
| Unknown/inactive role | 400/409 | Unknown role: X / Role is inactive: X |
| Missing defaultRole | 400 | defaultRole is required when frontmatter access_role is absent |
| Zero chunks | 400 | Document produced zero indexable chunks |
| Chunk not authorized | 403 | Not authorized to access this chunk |
| Chunk not found | 404 | Chunk not found |
| Document not found | 404 | Document not found |

### Role Hierarchy (`RoleHierarchyService`)

| Scenario | Status | Message |
|---|---|---|
| Unknown role | 400 | Unknown role: X |
| Inactive role | 409 | Role is inactive: X |
| Self-loop edge | 400 | Self-referencing role edges are not allowed |
| Duplicate edge | 409 | Role hierarchy edge already exists |
| Inactive edge endpoint | 409 | Hierarchy edges cannot involve inactive roles |
| Non-admin → admin edge | 400 | Non-administrator role cannot inherit from an administrator role |
| Cycle | 409 | Adding edge would create a cycle in the role hierarchy |
| Last admin deactivate/delete | 409 | Cannot <action> the last active administrator role |
| Role in use (users/docs/edges) | 409 | Cannot <action> role while ... |

### Admin User (`AdminUserService`)

| Scenario | Status | Message |
|---|---|---|
| Email exists | 409 | Email already registered |
| User not found | 404 | User not found |
| Self reset-password | 400 | Admins cannot reset their own password |
| Self role change | 400 | Admins cannot modify their own role |
| Modify admin account | 403 | Administrator accounts cannot be modified |
| Self deactivation | 400 | Admins cannot deactivate their own account |
| Last active admin | 409 | Cannot deactivate/delete the last active administrator |
| Self deletion | 400 | Admins cannot delete their own account |

## Error Body Format

- `ResponseStatusException` with a message string typically produces a plain-text or default Spring error body containing the message.
- `JwtAuthFilter` writes `{"error":"Password change required"}` as `application/json`.
- The frontend `extractApiError` reads `data.message`, `data.error`, or a string body, falling back to `err.message`.

## What Is Not Handled

- No global exception handler for unexpected `RuntimeException`; such exceptions propagate to the servlet container and typically yield HTTP 500 with a default error page/body.
- No dedicated validation exception handler for `@Valid` failures beyond `ResponseStatusException` thrown explicitly in services (controller-level `@Valid` on request bodies triggers Spring's default `MethodArgumentNotValidException`, which results in HTTP 400 with Spring's default validation error body).

## Related Documents

- [validation-rules.md](./validation-rules.md) — Validation rules.
- [authentication-api.md](./authentication-api.md) — Auth failure scenarios.
- [document-api.md](./document-api.md) — Document failure scenarios.
- [admin-user-api.md](./admin-user-api.md) — Admin user failure scenarios.
- [admin-role-api.md](./admin-role-api.md) — Admin role failure scenarios.
- [chat-api.md](./chat-api.md) — Chat failure scenarios.
- [conversation-api.md](./conversation-api.md) — Conversation failure scenarios.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/SecurityConfig.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/` (all controllers)
- `silo-frontend/src/api/client.js` (`extractApiError`)

---
*End of document. Classification: BACKEND — error handling.*