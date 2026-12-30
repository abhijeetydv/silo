---
title: "Code Review Guidelines"
document_id: "NERO-08-003"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Code Review Guidelines

## Purpose and Audience

This document describes what reviewers should look for when reviewing Silo changes.

**Audience:** Engineers reviewing pull requests.

**Access role:** ENGINEERING. Code review process.

**Note:** Review roles and checklists are Nero's fictional organizational procedures.

## Review Checklist

### General
- Change is justified by an issue or ADR.
- Tests cover the new behavior.
- Documentation updated if user-facing behavior changes.

### Backend
- Endpoints have correct authorization (`hasRole("ADMIN")` where required).
- `ResponseStatusException` used for business errors with correct HTTP status.
- Role names validated against `^[A-Z][A-Z0-9_]{1,63}$` where applicable.
- No hard-coded secrets; configuration via `.env` / environment variables.
- Migrations are additive; applied migrations are not edited.
- `spring.jpa.hibernate.ddl-auto=validate` compatibility (entities match schema).

### Security
- JWT validation not bypassed; token version checked.
- Role-based filtering applied at retrieval time (`role IN (...)`).
- Citations verified against retrieved chunks (`buildAuthoritativeCitations`).
- Chunk inspection checks `canAccess(callerRole, chunkRole)`.
- Password policy enforced on password change.

### Frontend
- API errors handled via `extractApiError`.
- 401 triggers `triggerUnauthorized()`.
- SSE stream handles missing terminal event.
- Role-based UI: admin-only controls hidden for non-admin users.

## Related Documents

- [pull-request-process.md](./pull-request-process.md)
- [development-workflow.md](./development-workflow.md)
- [testing-guidelines.md](./testing-guidelines.md)
- [security-overview.md](../06-security/security-overview.md)

## Source Paths

None — review guidelines are a procedural document.

---
*End of document. Classification: ENGINEERING — code review. Procedural details are fictional organizational context.*