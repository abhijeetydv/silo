---
title: "Security Incident Response"
document_id: "NERO-06-010"
access_role: "SECURITY"
tenant_id: "nero"
---

# Security Incident Response

## Purpose and Audience

This document describes Silo's security incident response procedures: detection, containment, eradication, recovery, and escalation.

**Audience:** Security engineers and incident responders.

**Access role:** SECURITY. Security incident response.

**Note:** Incident scenarios in this document are fictional simulations for preparedness, not historical production incidents.

## Incident Classification

| Severity | Example (fictional) | Response time | Lead |
|---|---|---|---|
| Critical | JWT signing key compromised | Immediate | Security lead |
| High | Cross-role document leakage observed | Within 1 hour | Security engineer |
| Medium | Expired temporary password abused | Within 4 hours | Security engineer |
| Low | Failed login spike | Next business day | Support escalation |

## Response Procedure

### 1. Detection

Sources of detection:
- Failed login spikes (monitor application logs for 401/403).
- User reports of unexpected document access.
- Audit of `role_hierarchy` changes (admin role edge additions).
- Citation inspection failures (403 on `GET /api/docs/chunks/{chunkId}`).

### 2. Containment

| Incident | Containment action |
|---|---|
| Compromised JWT / token | Have the user change their password (increments `tokenVersion`, invalidating all JWTs) or deactivate the account temporarily. |
| Compromised admin account | Deactivate the admin account (respecting last-admin protection); rotate `JWT_SECRET` if the signing key may be exposed. |
| Cross-role leakage | Review `role_hierarchy` edges; remove offending edges; inspect `vector_store` chunk metadata for incorrect `role` values and re-ingest affected documents with correct frontmatter `access_role`. |
| Expired temp password abuse | Deactivate the affected account; require admin-assisted reset. |

### 3. Eradication

- Remove unauthorized hierarchy edges via `DELETE /api/admin/roles/edges`.
- Delete or re-label misclassified documents via `DELETE /api/docs/{documentId}` or re-upload with correct frontmatter `access_role`.
- Rotate `JWT_SECRET` and re-issue credentials if key material may be compromised.
- Rotate `GEMINI_API_KEY` if key material may be exposed.

### 4. Recovery

- Confirm `getAccessibleRoleNames` returns expected sets for each role.
- Verify `ChatService.retrieveAuthorizedChunks` applies `role IN (accessible roles)` and check `vector_store` chunk metadata for any remaining mislabeled `role` values.
- Re-ingest affected documents with correct roles.
- Confirm users can only access expected documents (sample queries per role).
- Restore from backup if data was corrupted (see [backup-and-recovery.md](../07-infrastructure/backup-and-recovery.md)).

### 5. Post-Incident

- Record the incident, timeline, root cause, and corrective actions.
- Review role hierarchy and admin membership.
- Consider whether the incident indicates a control gap requiring an ADR or code change.

## Session Invalidation as Containment

`AdminUserService` operations that increment `tokenVersion` (password reset, role change, deactivation) invalidate all existing JWTs for the affected user. This is the primary mechanism to forcibly log out a compromised account.

## Last-Admin Protection and Break-Glass Recovery

Deactivating or deleting the last active administrator is rejected (HTTP 409). Ensure at least one active admin remains before revoking admin access.

If the last active administrator loses credentials, there is no self-service API recovery. Break-glass recovery requires authorized direct database intervention by Security and Infrastructure/DevOps to reactivate an admin account or reset credentials, followed by API-based recovery, immediate credential rotation, and an audit of active admin accounts.

## Escalation

Security incidents are escalated per [escalation-matrix.md](../10-operations/escalation-matrix.md). Security lead → engineering lead → product lead, depending on severity.

## Related Documents

- [security-overview.md](./security-overview.md) — Security model.
- [authentication-and-jwt.md](./authentication-and-jwt.md) — JWT and token versioning.
- [password-and-account-lifecycle.md](./password-and-account-lifecycle.md) — Account lifecycle.
- [role-hierarchy-security.md](./role-hierarchy-security.md) — Role hierarchy.
- [admin-user-api.md](../03-backend/admin-user-api.md) — Admin user operations.
- [admin-role-api.md](../03-backend/admin-role-api.md) — Role operations.
- [escalation-matrix.md](../10-operations/escalation-matrix.md) — Escalation contacts.
- [backup-and-recovery.md](../07-infrastructure/backup-and-recovery.md) — Restore from backup.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AdminUserService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtService.java`

---
*End of document. Classification: SECURITY — incident response. Scenarios are fictional simulations.*