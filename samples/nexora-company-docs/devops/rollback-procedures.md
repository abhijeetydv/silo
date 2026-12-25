---
document_id: DOC-037
title: Rollback Procedures
version: 1.1
last_updated: 2026-12-24
owner: Platform / Infrastructure Engineering
classification: CONFIDENTIAL
allowed_roles:
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: devops
status: active
---

# Rollback Procedures

## Purpose

Provide step-by-step procedures for rolling back Nexora Cloud services and database changes when a deployment causes issues. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

> No actual production credentials or destructive commands are included. All commands use fictional resources and placeholders.

## When to Rollback

Roll back when any of the following occur after a deployment:

- Service health endpoints return `DOWN` or fail repeatedly.
- Error rate (HTTP 5xx) exceeds baseline by >50% for 5 minutes.
- Critical business flows fail (order creation, payment).
- Database connection pool exhaustion or widespread query failures.
- Flyway migration failure prevents service startup.
- Kubernetes pods are in `CrashLoopBackOff`.

## Rollback Decision Authority

| Environment | Who Can Authorize | Approval Required |
|-------------|-------------------|-------------------|
| dev | Any backend engineer | None |
| staging | Tech lead or above | Tech lead |
| production | Engineering manager or ADMIN | Engineering manager |

## Rollback Method 1: Image Rollback (Recommended)

Roll back the container image to the previous stable version. This is the fastest and safest method for application-level issues.

### Step 1: Identify Previous Image Tag

```bash
# Check deployment history
kubectl rollout history deployment/order-service -n nexora-production

# Example output:
# deployment.apps/order-service
# REVISION  DATE               CHANGE-CAUSE
# 1         2026-12-20         Initial deploy
# 2         2026-12-24         image tag: abc123def (current, bad)
# 3         2026-11-20         image tag: def456ghi (previous, good)
```

### Step 2: Roll Back to Previous Revision

```bash
kubectl rollout undo deployment/order-service -n nexora-production --to-revision=3
```

Or set a specific image tag:

```bash
kubectl set image deployment/order-service \
  order-service=123456789012.dkr.ecr.ap-south-1.amazonaws.com/nexora/order-service:def456ghi \
  -n nexora-production
```

### Step 3: Verify Rollback

```bash
kubectl rollout status deployment/order-service -n nexora-production --timeout=300s
kubectl get pods -n nexora-production -l app=order-service
curl -s http://localhost:8083/actuator/health | jq .status
```

Expected: `UP`

## Rollback Method 2: Helm Rollback

If using Helm charts:

```bash
helm rollback order-service <revision> -n nexora-production
```

## Rollback Method 3: Database Rollback

Database rollbacks are more complex and risky than application rollbacks. Flyway community edition does not support automatic undo migrations.

### Option A: Forward Fix (Preferred)

Apply a new migration that corrects the problem:

1. Create a new `V__` migration file that reverses or fixes the change.
2. Test on dev/staging.
3. Deploy via the normal CD pipeline.

### Option B: Restore from Backup

If the database change causes data corruption:

1. Stop affected services.
2. Restore the RDS instance from a pre-deployment snapshot or point-in-time recovery.
3. Point services at the restored instance.
4. Restart services.

> Database restore is a last resort and requires Database Administration and Engineering Manager approval.

### Option C: Manual SQL Reversal

A DBA may run manual SQL to reverse specific changes (e.g., delete incorrectly inserted rows). Requires change approval.

## Rollback Checklist

- [ ] Identify the root cause of the issue.
- [ ] Confirm rollback is authorized (per decision authority table).
- [ ] Notify stakeholders (Slack channel `#engineering-incidents`).
- [ ] Execute image rollback.
- [ ] Verify health endpoints return `UP`.
- [ ] Verify smoke test passes.
- [ ] Monitor error rate for 15 minutes.
- [ ] Document the incident in `incidents/incident-response.md`.

## Post-Rollback

After a successful rollback:

1. Create a post-incident review (PIR) document.
2. Identify why the bad deployment passed CI/staging.
3. Fix the root cause and submit a new PR.
4. Re-deploy after the fix is verified.

## Escalation

| Condition | Escalate To |
|-----------|-------------|
| Rollback fails to resolve issue | Platform Engineering Lead |
| Database corruption suspected | Database Administration |
| Production unavailable >15 min | Engineering Manager + Incident Commander |
| Security-related rollback | Security Engineering |

## Related Documents

- `devops/deployment-procedures.md` — Deployment procedures
- `devops/ci-cd-pipeline.md` — CI/CD pipeline
- `database/migration-guidelines.md` — Flyway migrations
- `incidents/incident-response.md` — Incident response
- `incidents/production-runbook.md` — Production runbook

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-25 | Platform Engineering | Initial rollback procedures |
| 1.1 | 2026-12-24 | Platform Engineering | Added database rollback options and checklist |