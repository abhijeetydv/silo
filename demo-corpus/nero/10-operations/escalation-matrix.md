---
title: "Escalation Matrix"
document_id: "NERO-10-009"
access_role: "SUPPORT"
tenant_id: "nero"
---

# Escalation Matrix

## Purpose and Audience

This document describes how Silo issues are escalated within Nero.

**Audience:** Support engineers and on-call staff.

**Access role:** SUPPORT. Escalation guidance.

**Note:** Team names, role names (organizational), and contact names are fictional simulations.

## Escalation Path

| Level | Role (fictional) | When to escalate |
|---|---|---|
| L1 | Support engineer | Initial triage; common failures |
| L2 | Backend/Frontend/DevOps on-call | Code-level issues; infrastructure |
| L3 | Security engineer | Authentication, authorization, data leakage |
| L4 | Engineering lead | Cross-team decisions; release blocking |
| L5 | Product lead | Product impact; roadmap changes |

## Escalation Triggers

| Condition | Escalate to |
|---|---|
| Suspected cross-role data leakage | L3 Security |
| Repeated authentication failures | L2 Backend → L3 Security |
| Database corruption or extended outage | L2 DevOps → L4 Engineering lead |
| Product-impacting bug | L4 Engineering lead → L5 Product lead |
| Security incident (key compromise, etc.) | L3 Security → L4 Engineering lead |

## Contact Conventions (Fictional)

Escalation contacts are maintained in Nero's internal incident response system (not in this repository). Do not record personal contact information here.

## Related Documents

- [incident-management.md](./incident-management.md)
- [security-incident-response.md](../06-security/security-incident-response.md)
- [operational-runbook.md](./operational-runbook.md)

## Source Paths

None — escalation matrix is a procedural document.

---
*End of document. Classification: SUPPORT — escalation matrix. Contacts are fictional.*