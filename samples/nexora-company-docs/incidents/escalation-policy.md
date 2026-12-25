---
document_id: DOC-040
title: Escalation Policy
version: 1.1
last_updated: 2026-12-24
owner: Engineering Management
classification: RESTRICTED
allowed_roles:
  - ADMIN
tenant_id: nexora
document_type: incident
status: active
---

# Escalation Policy

## Purpose

Define escalation tiers, contacts, and response time expectations for Nexora Cloud production incidents. This document is RESTRICTED and restricted to the ADMIN role.

## Escalation Tiers

| Tier | Role | Contact | Response Time | Escalate After |
|------|------|---------|---------------|----------------|
| Tier 1 | Service on-call engineer | `#oncall-backend` or `#oncall-platform` (Slack) | 15 minutes | 30 minutes |
| Tier 2 | Team lead / Tech lead | Team lead (Slack + phone) | 30 minutes | 1 hour |
| Tier 3 | Engineering Manager | `eng-mgr@nexora.example.com` | 1 hour | 2 hours |
| Tier 4 | CTO / VP Engineering | `cto@nexora.example.com` | 2 hours | N/A |

## Escalation Workflow

1. **Tier 1:** The on-call engineer for the affected service responds first. They investigate using runbooks and troubleshooting guides.
2. **Tier 2:** If Tier 1 cannot resolve within 30 minutes, escalate to the team lead of the owning team.
3. **Tier 3:** If unresolved within 1 hour, escalate to the Engineering Manager, who may declare a major incident and involve additional resources.
4. **Tier 4:** If unresolved within 2 hours or the incident is SEV-1 with customer impact, escalate to the CTO/VP Engineering.

## On-Call Rotation

| Team | Rotation | Primary Contact | Secondary Contact |
|------|----------|-----------------|-------------------|
| Backend Engineering | Weekly | `#oncall-backend-primary` | `#oncall-backend-secondary` |
| Platform / Infrastructure | Weekly | `#oncall-platform-primary` | `#oncall-platform-secondary` |
| Security Engineering | Weekly | `#oncall-security-primary` | `#oncall-security-secondary` |

Rotations change every Monday at 09:00 IST. The current on-call schedule is maintained in PagerDuty (example tooling).

## Incident Severity and Escalation Mapping

| Severity | Initial Responder | Auto-Escalate To | Max Time Before Escalation |
|----------|-------------------|------------------|----------------------------|
| SEV-1 | Tier 1 | Tier 2 | 15 minutes |
| SEV-2 | Tier 1 | Tier 2 | 30 minutes |
| SEV-3 | Tier 1 | Tier 2 | 1 hour |
| SEV-4 | Tier 1 | N/A | Next business day |

## Security Incident Escalation

Security incidents (data breach, suspected compromise, unauthorized access) follow a separate escalation path:

1. Any engineer who suspects a security incident contacts Security Engineering immediately.
2. Security Engineering assumes Incident Commander role.
3. If confirmed, escalate to CTO and legal/compliance within 1 hour.
4. Customer notification per legal requirements (GDPR, etc.).

## Communication During Escalation

| Escalation Level | Communication Channel | Update Frequency |
|------------------|----------------------|------------------|
| Tier 1 | Slack incident channel | Every 15 minutes |
| Tier 2 | Slack + phone bridge | Every 30 minutes |
| Tier 3 | Slack + executive email | Every 30 minutes |
| Tier 4 | Executive bridge | Continuous |

## Escalation Do's and Don'ts

**Do:**
- Escalate early if uncertain; it's better to escalate and de-escalate.
- Document every escalation decision and time.
- Keep the incident channel updated.
- Involve Security Engineering for any security-related issue.

**Don't:**
- Wait too long before escalating a SEV-1.
- Handle a production incident alone; always get a second engineer.
- Share incident details with customers without Communications Lead approval.
- Escalate non-production issues through this path.

## Related Documents

- `incidents/incident-response.md` — Incident response procedure
- `incidents/production-runbook.md` — Production runbook
- `security/security-overview.md` — Security overview

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-25 | Engineering Management | Initial escalation policy |
| 1.1 | 2026-12-24 | Engineering Management | Added security incident escalation and do's/don'ts |