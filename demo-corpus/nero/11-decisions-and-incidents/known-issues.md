---
title: "Known Issues"
document_id: "NERO-11-008"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Known Issues

## Purpose and Audience

This document records known issues and limitations in the current Silo implementation.

**Audience:** Engineers operating or extending Silo.

**Access role:** ENGINEERING. Cross-team engineering.

## Known Issues

| ID | Issue | Impact | Workaround |
|---|---|---|---|
| KI-001 | No frontend test suite | Frontend changes are not automatically verified | Manual verification against a running backend |
| KI-002 | `closureCache` is in-process only | Multi-instance role changes may take effect unevenly | Single-instance deployment; cache recomputes on miss |
| KI-003 | No explicit token revocation list | Compromised session token valid until expiration or session invalidation via account/password/role update | Deactivate account or trigger password reset to invalidate sessions; escalate suspected signing-key compromise to Security |
| KI-004 | No MFA | Single-factor authentication only | None |
| KI-005 | `tenant_id` metadata not enforced | No tenant isolation (single-tenant by design) | None |
| KI-006 | Role enforcement is application-layer | No database row-level security | None |
| KI-007 | No user-facing conversation deletion | Orphaned conversations persist after user deletion | None (handle cleanup only via approved engineering/admin procedures) |
| KI-008 | No document versioning | Re-upload replaces previous version irreversibly | None |
| KI-009 | No automated backups | Data loss risk | Manual backup per infrastructure backup-and-recovery procedures |
| KI-010 | No production deployment | Local development only | None |
| KI-011 | Existing project docs disagree with implementation | PRD/TRD describe PDF, inline tags, self-registration, no streaming — none implemented | Use this corpus as authoritative |

## Discrepancy Log

| Source | Claim | Actual implementation |
|---|---|---|
| `docs/PRD.md` F2 | PDF ingestion supported | `.md` files only |
| `docs/PRD.md` F2 | Inline `<!-- role: -->` tags | YAML frontmatter `access_role` only |
| `docs/PRD.md` F2 | Default role `ADMIN` | `defaultRole` required when frontmatter absent |
| `docs/PRD.md` §4 | Streaming is a non-goal | `/api/chat/stream` implemented |
| `docs/TRD.md` §4 | `POST /api/auth/register` exists | No registration endpoint; admin-only creation |
| `docs/TRD.md` §5 | `RetrievalAugmentationAdvisor` used | Not used; `ChatService` calls `ChatClient` directly |
| `docs/TRD.md` §5 | topK 4–5, threshold 0.5–0.65 | topK 8, threshold 0.50 |

## Related Documents

- [product-limitations.md](../01-product/product-limitations.md)
- [architecture-decision-records.md](../02-architecture/architecture-decision-records.md)
- [security-threat-model.md](../06-security/security-threat-model.md)

## Source Paths

- `silo-backend/` (implementation)
- `docs/PRD.md`, `docs/TRD.md`, `docs/ROADMAP.md` (existing project documentation with discrepancies)

---
*End of document. Classification: ENGINEERING — known issues.*