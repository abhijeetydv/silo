---
title: "Incident Scenarios (Simulations)"
document_id: "NERO-11-007"
access_role: "SUPPORT"
tenant_id: "nero"
---

# Incident Scenarios (Simulations)

## Purpose and Audience

This document presents fictional incident scenarios for training and preparedness. All scenarios are explicitly **simulations**, not historical production incidents.

**Audience:** Support engineers, security engineers, and incident responders.

**Access role:** SUPPORT. Operational guidance.

## Scenario 1: Expired JWT Blocks a Backend Engineer (Fictional)

**Situation:** Riley, a backend engineer, returns after two weeks of leave and cannot sign in. Her JWT has expired (24-hour default).

**Symptoms:** Login succeeds, but subsequent API calls return 401; the frontend shows "Session expired. Please sign in again."

**Diagnosis:** JWT expiration (`app.jwt.expiration-ms`, default 86400000 ms).

**Remediation:** Sign in again to obtain a fresh JWT. If expirations are operationally problematic, consider increasing `JWT_EXPIRATION_MS` (a configuration change requiring redeploy).

## Scenario 2: Cross-Role Leakage Suspected (Fictional)

**Situation:** A security engineer notices that an INTERN's chat answer references content that appears to come from an ADMIN-tagged runbook.

**Symptoms:** Answer contains company-specific claims not in INTERN-accessible documents.

**Diagnosis:** Possible mislabeled document access role at ingestion or an overly permissive role hierarchy configuration.

**Remediation:**
1. Record the affected user's role, query, timestamp, and any cited document titles without sharing sensitive content.
2. Escalate immediately to Security and Engineering per [escalation-matrix.md](../10-operations/escalation-matrix.md) and [security-incident-response.md](../06-security/security-incident-response.md) for role-hierarchy audit, vector-store metadata forensics, and document re-ingestion.

## Scenario 3: Last Admin Lockout (Fictional)

**Situation:** An administrator deactivates the only other admin account, then loses access to their own account.

**Symptoms:** No active administrator remains; admin operations are unavailable.

**Diagnosis:** Silo prevents deactivating/deleting the last active administrator via API, but if the remaining admin loses credentials, there is no self-service recovery.

**Remediation:** Escalate to Security and Infrastructure/DevOps leads per [escalation-matrix.md](../10-operations/escalation-matrix.md) for break-glass recovery. Support engineers must not attempt direct database intervention.

## Scenario 4: Failed SSE Stream (Fictional)

**Situation:** A frontend engineer's chat stream stops mid-answer with "Stream ended unexpectedly."

**Symptoms:** `done`/`error` event never arrives; `SseEmitter` times out at 120s.

**Diagnosis:** LLM generation exceeded the stream timeout, or the network connection dropped.

**Remediation:** Retry the query; check backend logs for LLM errors; consider whether the question requires a very long answer.

## How to Use These Scenarios

- Use them in onboarding and incident-response drills.
- Map each scenario to the relevant troubleshooting document in `10-operations/`.
- Do not treat them as real incidents; they are fictional simulations.

## Related Documents

- [incident-management.md](../10-operations/incident-management.md)
- [escalation-matrix.md](../10-operations/escalation-matrix.md)
- [security-incident-response.md](../06-security/security-incident-response.md)
- [security-threat-model.md](../06-security/security-threat-model.md)

## Source Paths

None — incident scenarios are fictional simulations, not tied to source code.

---
*End of document. Classification: SUPPORT — incident simulations. All scenarios are fictional.*