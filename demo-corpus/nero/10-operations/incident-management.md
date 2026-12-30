---
title: "Incident Management"
document_id: "NERO-10-008"
access_role: "SUPPORT"
tenant_id: "nero"
---

# Incident Management

## Purpose and Audience

This document describes Silo's incident management process: classification, response, and escalation.

**Audience:** Support engineers and incident responders.

**Access role:** SUPPORT. Incident management.

**Note:** Incident scenarios and contact names are fictional simulations, not historical incidents.

## Incident Classification

| Severity | Definition | Example (fictional) |
|---|---|---|
| Critical | Service unavailable or suspected cross-role data access | Service outage; suspected unauthorized access across roles (escalate to Security) |
| High | Core feature broken for many users | Chat unavailable; login broken |
| Medium | Feature degraded for some users | Streaming slow; document upload intermittent |
| Low | Minor cosmetic or single-user issue | Typo in UI; single failed upload |

## Response Process

1. **Detect:** User report, monitoring alert, or failed test.
2. **Classify:** Assign severity per the table above.
3. **Contain:** Deactivate affected user accounts if authorized, or escalate immediately to Security and Admin teams for session invalidation, role-hierarchy changes, and secret rotation (see [security-incident-response.md](../06-security/security-incident-response.md) and [escalation-matrix.md](./escalation-matrix.md)).
4. **Investigate:** Use troubleshooting documents in this section.
5. **Resolve:** Apply fix; verify with tests and smoke checks.
6. **Post-incident:** Record timeline, root cause, corrective actions.

## Session Invalidation and Security Containment

For suspected account compromise or cross-role data exposure, escalate to Security and Admin per [escalation-matrix.md](./escalation-matrix.md). Security and Admin teams handle forced session invalidation (via password reset, role change, or account deactivation) and containment procedures documented in [security-incident-response.md](../06-security/security-incident-response.md).

## Related Documents

- [security-incident-response.md](../06-security/security-incident-response.md)
- [escalation-matrix.md](./escalation-matrix.md)
- [operational-runbook.md](./operational-runbook.md)
- [common-failures.md](./common-failures.md)

## Source Paths

None — operational incident management process (see [security-incident-response.md](../06-security/security-incident-response.md) for security containment source paths).

---
*End of document. Classification: SUPPORT — incident management. Scenarios are fictional simulations.*