---
title: "ADR-001: Dynamic Role Hierarchy"
document_id: "NERO-11-001"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# ADR-001: Dynamic Role Hierarchy

## Status

**Reconstructed.** This ADR explains the rationale behind Silo's dynamic role hierarchy based on code inspection. It is not a historical record of a decision meeting.

## Context

Silo needs to control which documents each role can read. An early hard-coded approach (an enum with fixed `allowedRoles()` sets, as sketched in `docs/TRD.md` and `docs/ROADMAP.md`) would require a code change and redeploy every time access rules change. Nero's organizational structure evolves, and access rules must be configurable at runtime without code changes.

## Decision

Roles are persistent database entities (`roles` table), and access rules are directed edges in a `role_hierarchy` table. Edge PARENT → CHILD means PARENT can read documents assigned to CHILD. Access is computed transitively (BFS closure) at retrieval time by `RoleHierarchyService.getAccessibleRoleNames`.

## Consequences

### Positive
- Access rules can be added/removed at runtime via `/api/admin/roles/edges` without code changes.
- Multiple parents and transitive access are supported naturally.
- Role activation/deactivation is supported.

### Negative
- Access computation is in Java, not enforced by database row-level security.
- `closureCache` is in-process only; multi-instance deployments have brief inconsistency after role changes.
- Cycle and admin-boundary rules must be enforced in application code.

## Alternatives Considered

- Hard-coded enum roles (rejected: requires redeploy for access changes).
- Document-level ACLs (rejected: too granular for Silo's needs; role-based is simpler).

## Related Documents

- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md)
- [authorization-architecture.md](../02-architecture/authorization-architecture.md)
- [role-hierarchy-security.md](../06-security/role-hierarchy-security.md)
- [admin-role-api.md](../03-backend/admin-role-api.md)

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleEntity.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleHierarchyEdge.java`
- `silo-backend/src/main/resources/db/migration/V3__dynamic_roles_and_hierarchy.sql`

---
*End of document. Classification: ENGINEERING — ADR. Reconstructed explanation, not a historical record.*