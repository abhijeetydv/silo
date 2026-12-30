---
title: "Role Management Interface"
document_id: "NERO-04-007"
access_role: "ADMIN"
tenant_id: "nero"
---

# Role Management Interface

## Purpose and Audience

This document describes the Admin Roles & Access Management UI: role listing, creation, editing, activation/deactivation, deletion, and hierarchy edge management.

**Audience:** Frontend engineers and administrators.

**Access role:** ADMIN. Role administration UI.

**Note:** This document describes the frontend UI for role management. The backend endpoints are documented in [admin-role-api.md](../03-backend/admin-role-api.md). Both are gated behind the ADMIN role.

## AdminRolesPanel

`silo-frontend/src/components/AdminRolesPanel.jsx`.

### State

- `roles`, `edges`, `loading`, `loadError`.
- Create role form: `showCreateForm`, `createName`, `createDisplayName`, `createIsAdmin`, `creating`.
- Edit: `editingRoleId`, `editingDisplayName`, `savingEditId`.
- Role actions: `confirmRoleAction`, `roleActionBusyId`.
- Edge form: `parentRoleId`, `childRoleId`, `addingEdge`.
- Edge removal: `confirmRemoveEdge`, `removingEdgeKey`.
- `status`, `error`.

### Derived Helpers

- `buildHierarchyMaps(roles, edges)` → `roleById`, `directChildrenById`, `directParentsById`.
- `collectReachableIds(startRoleId, adjacencyById)` → BFS reachable IDs (excludes start role).
- `getInheritedDescendantIds` / `getInheritedAncestorIds`.
- `existingEdgeSet`, `selectedParent`, `selectedChild`.
- `isSameRoleEdge`, `isDuplicateEdge`, `isNonAdminToAdminEdge`, `canSubmitEdge`.

### Role Table

Columns: Role (badge), Display Name (inline edit), Authority (`authority-badge` admin/standard), Status (`status-badge` active/inactive), Actions (Deactivate/Reactivate, Delete).

- Inline edit: input + Save/Cancel.
- Deactivation confirmation warns: "Deactivating does NOT automatically remove hierarchy edges."
- Deletion confirmation warns: fails if role has users, documents, or edges.

### Add Access Rule Form

- "Role that gets access" select (parent).
- "Role whose documents become accessible" select (child).
- Validation messages:
  - "Select two different roles."
  - "This access rule already exists."
  - "A standard role cannot be granted access to an administrator role."
  - "Only active roles can be connected; circular rules are rejected by the server."
- Submit → `POST /api/admin/roles/edges`.

### Access Rules List

- `dag-edge-list` of `dag-edge-item` rows: `{parent} → {child}` with "(parent can access child docs)" and a Remove button.
- Remove → confirmation → `DELETE /api/admin/roles/edges?parentRoleId=...&childRoleId=...`.

### Access Overview

- `dag-grid` of `dag-node-card`s, one per role:
  - Role badge, authority badge, status badge.
  - Display name.
  - Access detail rows: Own docs, Direct access (children), Inherited access (indirect descendants), Accessible by (ancestors).
  - Inactive roles shown dimmed with dashed border.

## Role Creation Form

Fields: Role Name (max 64, placeholder "ENGINEERING_LEAD"), Display Name (max 100), Administrator authority checkbox (`isAdmin`).
Helper text: "Administrator authority (isAdmin) — grants admin API access; does not bypass role access rules".

## Edge Validation (Client + Server)

Client-side (`canSubmitEdge`): requires both IDs, not same, not duplicate, not non-admin→admin, not adding.
Server-side (`RoleHierarchyService.addEdge`): additionally checks active roles, cycle prevention, and advisory locking.

## Related Documents

- [admin-role-api.md](../03-backend/admin-role-api.md) — Backend admin role endpoints.
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) — Role DAG design.
- [authorization-architecture.md](../02-architecture/authorization-architecture.md) — Authorization model.
- [role-hierarchy-security.md](../06-security/role-hierarchy-security.md) — Role hierarchy security.
- [frontend-api-integration.md](./frontend-api-integration.md) — API client.
- [frontend-error-handling.md](./frontend-error-handling.md) — Error handling.

## Source Paths

- `silo-frontend/src/components/AdminRolesPanel.jsx`
- `silo-frontend/src/components/AdminPanel.jsx`
- `silo-frontend/src/api/client.js`
- `silo-frontend/src/styles.css`

---
*End of document. Classification: ADMIN — admin role management UI.*