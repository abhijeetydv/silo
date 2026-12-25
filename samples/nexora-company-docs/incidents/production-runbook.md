---
document_id: DOC-039
title: Production Runbook
version: 1.2
last_updated: 2026-12-24
owner: Platform / Infrastructure Engineering
classification: RESTRICTED
allowed_roles:
  - ADMIN
tenant_id: nexora
document_type: runbook
status: active
---

# Production Runbook

## Purpose

Provide operational procedures for running Nexora Cloud in production, including health checks, monitoring, scaling, and common operational tasks. This document is RESTRICTED and restricted to the ADMIN role.

> No actual production credentials or destructive commands are included. All commands use fictional resources and placeholders.

## Production Environment Summary

| Component | Configuration |
|-----------|---------------|
| Kubernetes cluster | EKS, 3 node groups, `ap-south-1` |
| Services | 8 microservices + API Gateway |
| Database | Amazon RDS PostgreSQL 16, Multi-AZ |
| Cache | Amazon ElastiCache Redis 7 |
| Messaging | Amazon MSK Kafka 3.x, 3 brokers |
| Load balancer | Application Load Balancer, TLS terminated |
| Object storage | Amazon S3 |
| Monitoring | CloudWatch, Prometheus, Grafana |
| Tracing | OpenTelemetry |
| Logging | Structured JSON, CloudWatch Logs |

## Health Checks

### Service Health Endpoint

Each service exposes `/actuator/health` (Spring Boot Actuator):

```bash
# Via Kubernetes port-forward
kubectl port-forward -n nexora-production svc/order-service 8083:80 &
curl -s http://localhost:8083/actuator/health | jq .
```

Expected response:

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

### Kubernetes Readiness/Liveness

- Readiness probe: `/actuator/health` — must return 200 before receiving traffic.
- Liveness probe: `/actuator/health/liveness` — restarts pod if failing.
- Startup probe: allows up to 60 seconds for cold start.

## Monitoring and Dashboards

### CloudWatch Alarms

| Alarm | Metric | Threshold | Action |
|-------|--------|-----------|--------|
| High error rate | HTTP 5xx > 5% | 5 minutes | Page on-call |
| High latency | p99 > 2s | 5 minutes | Notify on-call |
| Database CPU | > 80% | 10 minutes | Investigate |
| Kafka consumer lag | > 10,000 | 15 minutes | Investigate |
| DLQ depth | > 100 messages | 5 minutes | Investigate |
| Redis memory | > 85% | 10 minutes | Scale ElastiCache |

### Grafana Dashboards

| Dashboard | Purpose |
|-----------|---------|
| Service overview | Request rate, error rate, latency (RED metrics) per service |
| Database | Connections, queries, CPU, storage |
| Kafka | Topics, consumer lag, under-replicated partitions |
| Redis | Memory, hit ratio, evictions, connections |
| Business metrics | Orders, payments, subscriptions per tenant |

## Common Operational Tasks

### Task 1: Scale a Service

```bash
# Scale order-service to 5 replicas
kubectl scale deployment order-service --replicas=5 -n nexora-production

# Verify
kubectl get deployment order-service -n nexora-production
```

### Task 2: Restart a Service

```bash
kubectl rollout restart deployment order-service -n nexora-production
kubectl rollout status deployment order-service -n nexora-production
```

### Task 3: View Logs

```bash
# Current logs
kubectl logs -n nexora-production deployment/order-service --tail=100

# Follow logs
kubectl logs -n nexora-production deployment/order-service -f

# Logs for a specific pod
kubectl logs -n nexora-production pod/order-service-abc123 --tail=200
```

### Task 4: Check Database Connections

```bash
# Run via DBA access only (example)
kubectl exec -n nexora-production deployment/order-service -- \
  psql -h <rds-endpoint> -U nexora_order_service -d nexora \
  -c "SELECT count(*) FROM pg_stat_activity WHERE state = 'active';"
```

### Task 5: Enable Feature Flag

Feature flags are managed via a configuration service (example):

```bash
# Example only - actual mechanism may vary
kubectl patch configmap feature-flags -n nexora-production \
  --type merge -p '{"data":{"new-payment-flow":"true"}}'
```

## Incident Execution (from production)

When a production incident occurs:

1. Open the incident bridge.
2. Declare severity per `incidents/incident-response.md`.
3. Consult relevant runbook (`troubleshooting/` for domain-specific issues).
4. If unsure, escalate per `incidents/escalation-policy.md`.
5. Document actions and timeline.
6. Close incident and schedule PIR.

## Contact Information

| Role | Contact | Escalation Tier |
|------|---------|-----------------|
| Backend on-call | `#oncall-backend` (Slack) | Tier 1 |
| Platform on-call | `#oncall-platform` (Slack) | Tier 1 |
| Security on-call | `#oncall-security` (Slack) | Tier 2 |
| Engineering Manager | `eng-mgr@nexora.example.com` | Tier 3 |
| CTO | `cto@nexora.example.com` | Tier 4 |

> Contact details are fictional examples for documentation purposes.

## Related Documents

- `incidents/incident-response.md` — Incident response procedure
- `incidents/escalation-policy.md` — Escalation policy
- `troubleshooting/` — Domain-specific troubleshooting guides
- `devops/deployment-procedures.md` — Deployment procedures
- `devops/rollback-procedures.md` — Rollback procedures

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-25 | Platform Engineering | Initial production runbook |
| 1.1 | 2026-11-30 | Platform Engineering | Added CloudWatch alarms and Grafana dashboards |
| 1.2 | 2026-12-24 | Platform Engineering | Added operational tasks and contact information |