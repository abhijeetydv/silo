---
document_id: DOC-036
title: Deployment Procedures
version: 1.2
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

# Deployment Procedures

## Purpose

Provide step-by-step procedures for deploying Nexora Cloud services to dev, staging, and production environments. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

> No actual production credentials or destructive commands are included. All commands use fictional resources and placeholders.

## Preconditions

Before deploying:

1. The change is merged to `main` via an approved pull request.
2. CI pipeline is green (build, tests, static analysis).
3. The deploying engineer has the required role:
   - dev: Any authenticated developer.
   - staging: Tech lead or above.
   - production: Engineering manager or above.
4. For database schema changes, Database Administration review is complete.
5. For security-sensitive changes, Security Engineering review is complete.

## Required Permissions

| Environment | Required Role | Required Permission |
|-------------|---------------|---------------------|
| dev | BACKEND | Kubernetes namespace `nexora-dev` write |
| staging | BACKEND + Tech Lead approval | Kubernetes namespace `nexora-staging` write |
| production | ADMIN + Eng Manager approval | Kubernetes namespace `nexora-production` write |

## Deployment Steps (All Environments)

### Step 1: Verify CI is Green

Confirm the GitHub Actions CI workflow passed for the target commit.

### Step 2: Build and Push Docker Image

```bash
# Example only - actual build done by GitHub Actions
docker build -t 123456789012.dkr.ecr.ap-south-1.amazonaws.com/nexora/order-service:abc123def \
  services/order-service

aws ecr get-login-password --region ap-south-1 | \
  docker login --username AWS --password-stdin 123456789012.dkr.ecr.ap-south-1.amazonaws.com

docker push 123456789012.dkr.ecr.ap-south-1.amazonaws.com/nexora/order-service:abc123def
```

### Step 3: Run Flyway Migrations (if schema changed)

Migrations run automatically as part of the CD pipeline before deployment. For manual execution:

```bash
# Example only - DBA performs this in production
./mvnw flyway:migrate -pl services/order-service \
  -Dflyway.url=jdbc:postgresql://<rds-endpoint>:5432/nexora \
  -Dflyway.user=nexora_order_service \
  -Dflyway.password=${DB_PASSWORD}
```

### Step 4: Deploy to Kubernetes

Using Helm (example):

```bash
helm upgrade --install order-service nexora/charts/order-service \
  --namespace nexora-production \
  --set image.tag=abc123def \
  --set replicas=3 \
  --set resources.limits.cpu=500m \
  --set resources.limits.memory=512Mi
```

### Step 5: Verify Deployment

```bash
# Check rollout status
kubectl rollout status deployment/order-service -n nexora-production --timeout=300s

# Check pods are running
kubectl get pods -n nexora-production -l app=order-service

# Check health endpoint (via port-forward or ingress)
kubectl port-forward -n nexora-production svc/order-service 8083:80 &
curl -s http://localhost:8083/actuator/health | jq .
```

Expected health response:

```json
{
  "status": "UP",
  "components": {
    "db": { "status": "UP" },
    "redis": { "status": "UP" },
    "kafka": { "status": "UP" }
  }
}
```

### Step 6: Smoke Test

Run critical business flows:
1. Create an order via the API.
2. Verify the order appears in the order list.
3. Verify Kafka events are produced (`order.created`).

## Environment-Specific Procedures

### Dev

- Deployed automatically on merge to `main`.
- No approval required.
- Flyway migrations run on every deployment.
- Data is reset periodically.

### Staging

- Manual promotion from dev.
- Requires tech lead approval.
- Mirrors production configuration.
- Used for QA and integration testing.

### Production

- Manual promotion from staging.
- Requires engineering manager approval.
- Deployments during business hours only (IST 09:30–17:30) unless emergency.
- Two engineers must be present for production deployments.
- Post-deployment monitoring for 30 minutes.

## Deployment Verification Checklist

- [ ] All service pods are `Running` and `Ready`.
- [ ] Health endpoints return `UP` for all services.
- [ ] No new critical errors in CloudWatch logs.
- [ ] Prometheus error rate is below baseline.
- [ ] Smoke test passes (order creation flow).
- [ ] Kafka consumer lag is near zero.
- [ ] Database connection pool usage is normal.

## Failure Handling During Deployment

| Failure | Action |
|---------|--------|
| Pods fail to start | Check `kubectl describe pod` and logs; roll back if unresolved in 10 min |
| Health check fails | Roll back to previous image |
| Flyway migration fails | Halt deployment; restore database from backup if needed |
| Smoke test fails | Roll back and investigate |

## Rollback

See `devops/rollback-procedures.md` for full rollback procedures.

## Related Documents

- `devops/ci-cd-pipeline.md` — CI/CD pipeline
- `devops/rollback-procedures.md` — Rollback procedures
- `database/migration-guidelines.md` — Flyway migrations
- `incidents/production-runbook.md` — Production incident procedures

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-20 | Platform Engineering | Initial deployment procedures |
| 1.1 | 2026-11-20 | Platform Engineering | Added verification checklist and failure handling |
| 1.2 | 2026-12-24 | Platform Engineering | Added environment-specific procedures |