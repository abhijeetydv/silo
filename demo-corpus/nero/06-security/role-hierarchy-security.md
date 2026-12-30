---
title: "Role Hierarchy Security"
document_id: "NERO-06-005"
access_role: "SECURITY"
tenant_id: "nero"
---

# Role Hierarchy Security

## Purpose and Audience

This document analyzes the security properties of Silo's role hierarchy: DAG semantics, transitive access, cycle prevention, admin boundary, and the separation of administrative authority from document visibility.

**Audience:** Security engineers.

**Access role:** SECURITY. Role hierarchy security.

## DAG Semantics

- Edge PARENT → CHILD: PARENT can read CHILD's documents.
- Access is transitive (BFS closure).
- Multiple parents permitted; access is the union of reachable descendants.
- No self-loops (database CHECK + application check).
- No cycles (application `isReachable` check before edge insertion).
- Only active roles participate; inactive roles are excluded from the graph.

## Security Properties

| Property | Status | Enforcement |
|---|---|---|
| Transitive access | Guaranteed | BFS in `getAccessibleRoleNames` |
| No parent access by default | Guaranteed | Access flows parent→child only |
| Multiple parents | Supported | BFS handles diamonds |
| Cycle prevention | Guaranteed | `isReachable` rejects cycle-creating edges |
| Self-loop prevention | Guaranteed | CHECK constraint + application check |
| Non-admin cannot inherit admin | Guaranteed | `addEdge` rejects `!parent.isAdmin() && child.isAdmin()` |
| Admin authority ≠ document visibility | Guaranteed | `is_admin` → API access only; documents via DAG |
| Last admin protection | Guaranteed | Cannot deactivate/delete last active admin role |

## Access Computation Trust

`getAccessibleRoleNames` reads from the live `roles` and `role_hierarchy` tables and caches results in `closureCache` (invalidated after write commits). The cache is in-process only; multi-instance deployments have independent caches.

## Administrative Authority

`RoleEntity.is_admin`:
- Grants `ROLE_ADMIN` → `/api/admin/**` endpoints.
- Does **not** grant document visibility.
- ADMIN's document access requires explicit DAG edges (default: ADMIN → BACKEND → INTERN).

## Default Hierarchy Security

Seeded by V3: INTERN, BACKEND, ADMIN; edges ADMIN → BACKEND, BACKEND → INTERN.

Result: ADMIN transitively reads all three; INTERN reads only INTERN. No role reads "upstream" (e.g., INTERN cannot read ADMIN or BACKEND documents).

## Related Documents

- [security-overview.md](./security-overview.md) — Security model.
- [authorization-and-access-control.md](./authorization-and-access-control.md) — Authorization.
- [document-access-enforcement.md](./document-access-enforcement.md) — Document access.
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) — Role hierarchy design.
- [admin-role-api.md](../03-backend/admin-role-api.md) — Role management.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleEntity.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleHierarchyEdge.java`
- `silo-backend/src/main/resources/db/migration/V3__dynamic_roles_and_hierarchy.sql`

---
*End of document. Classification: SECURITY — role hierarchy security.*