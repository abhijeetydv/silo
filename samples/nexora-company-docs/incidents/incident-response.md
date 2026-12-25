---
document_id: DOC-038
title: Incident Response Procedure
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

# Incident Response Procedure

## Purpose

Define how Nexora Cloud responds to production incidents, including severity classification, roles, communication, and post-incident review. This document is RESTRICTED and restricted to the ADMIN role.

## Incident Severity Levels

| Severity | Definition | Example | Response Time |
|----------|------------|---------|---------------|
| SEV-1 | Critical outage affecting all customers; core functionality unavailable | Payment processing down for all tenants | 15 minutes |
| SEV-2 | Major degradation affecting many customers | Order creation slow/failing for one region | 30 minutes |
| SEV-3 | Minor issue affecting limited customers | Single service degraded, workaround available | 1 hour |
| SEV-4 | Cosmetic or low-impact issue | Typo in UI, non-critical feature broken | Next business day |

## Incident Roles

| Role | Responsibility |
|------|----------------|
| Incident Commander (IC) | Leads the response, makes decisions, declares severity |
| Scribe | Documents timeline, actions, and decisions |
| Technical Lead | Leads technical investigation and fix |
| Communications Lead | Updates stakeholders and customers |
| Engineering Manager | Approves production changes and rollbacks |

## Incident Response Workflow

### Step 1: Detection

Incidents are detected via:
- CloudWatch alarms (error rate, latency, CPU, memory).
- PagerDuty alerts (example tooling).
- Customer support tickets.
- Engineer observation.

### Step 2: Declaration

The first responder declares the incident, assigns severity, and becomes the initial Incident Commander.

### Step 3: Response

1. **Assemble the incident bridge** (video call).
2. **Assign roles** (IC, Scribe, Technical Lead, Communications Lead).
3. **Investigate** using runbooks (`troubleshooting/`, `incidents/production-runbook.md`).
4. **Mitigate** (rollback, scale, restart, feature flag disable).
5. **Verify** the fix restores service.
6. **Close** the incident and document the timeline.

### Step 4: Communication

| Audience | Channel | Frequency |
|----------|---------|-----------|
| Engineering team | Slack `#engineering-incidents` | Every 30 min during active incident |
| Customer support | Slack `#support-escalations` | Every hour |
| Affected customers | Status page (status.nexora.example.com) | On SEV-1/SEV-2 |
| Executive leadership | Email | SEV-1 only |

### Step 5: Post-Incident Review (PIR)

Within 3 business days of incident closure:

1. Complete the PIR template.
2. Blameless postmortem meeting.
3. Identify action items (fixes, runbook improvements, monitoring gaps).
4. Track action items to completion.

## PIR Template

| Field | Content |
|-------|---------|
| Incident ID | `INC-2026-1224-001` |
| Severity | SEV-1/2/3/4 |
| Start time | ISO 8601 |
| End time | ISO 8601 |
| Duration | Minutes |
| Root cause | Summary |
| Impact | Customers affected, duration |
| Timeline | Chronological list of events |
| Action items | Owner + due date |
| Lessons learned | What went well, what to improve |

## Related Documents

- `incidents/production-runbook.md` — Production runbook
- `incidents/escalation-policy.md` — Escalation contacts and tiers
- `troubleshooting/` — Domain-specific troubleshooting
- `devops/rollback-procedures.md` — Rollback procedures

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-25 | Engineering Management | Initial incident response |
| 1.1 | 2026-12-24 | Engineering Management | Added severity levels and PIR template |