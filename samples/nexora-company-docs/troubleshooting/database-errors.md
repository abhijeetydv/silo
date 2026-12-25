---
document_id: DOC-031
title: Database Errors — Troubleshooting Guide
version: 1.2
last_updated: 2026-12-24
owner: Database Administration
classification: CONFIDENTIAL
allowed_roles:
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: troubleshooting
status: active
---

# Database Errors — Troubleshooting Guide

## Purpose

Provide step-by-step troubleshooting for PostgreSQL database failures in Nexora Cloud. Covers connection pool exhaustion, connection refused, slow queries, deadlocks, and Flyway migration failures. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

## Entry Point

Symptoms include:
- HTTP 500/503 errors from services
- `Connection refused` or `Timeout acquiring connection` in logs
- Slow API responses (>2 seconds)
- Flyway migration validation failures on startup

## Scenario 1: Connection Pool Exhaustion

### Problem

All HikariCP connections in a service pool are in use; new requests wait and time out.

### Symptoms

- Service logs show: `Timeout acquiring connection` or `Connection pool exhausted`.
- API latency increases sharply.
- Database CPU and connection count near `max_connections`.

### Possible Causes

1. `maximum-pool-size` too low for traffic.
2. Long-running transactions holding connections.
3. Connection leaks (connections not returned to pool).
4. Downstream database slow, causing queries to take longer.

### Diagnostic Commands

Check active connections per service:

```sql
-- Run against the relevant RDS instance (example only)
SELECT application_name, state, count(*)
FROM pg_stat_activity
GROUP BY application_name, state
ORDER BY count DESC;
```

Check HikariCP metrics:

```bash
# Prometheus query (example)
hikaricp_connections_active{service="order-service"}
hikaricp_connections_pending{service="order-service"}
```

Check service logs:

```bash
kubectl logs -n nexora-production deployment/order-service --tail=200 | grep -i "connection\|pool\|timeout"
```

Example illustrative log:

```json
{
  "timestamp": "2026-12-24T10:30:00Z",
  "level": "ERROR",
  "service": "order-service",
  "message": "Timeout acquiring connection from pool",
  "correlationId": "req_123456",
  "pool": "order-service-pool",
  "activeConnections": 10,
  "maxConnections": 10
}
```

### Step-by-Step Resolution

1. Identify long-running queries:

```sql
SELECT pid, now() - query_start AS duration, query
FROM pg_stat_activity
WHERE state = 'active' AND now() - query_start > interval '5 seconds'
ORDER BY duration DESC;
```

2. If a query is stuck, consider cancelling it (DBA only):

```sql
SELECT pg_cancel_backend(<pid>);
```

3. Temporarily increase `maximum-pool-size` in the service configuration (e.g., 10 → 15) and redeploy.
4. Fix connection leaks: ensure all repository calls use try-with-resources or Spring's transaction management.
5. Investigate slow queries and add indexes (see Slow Queries scenario).

### Expected Result

Connection pool usage returns to normal (<70% utilization); API latency improves.

### Escalation Conditions

- Pool exhaustion persists after increasing pool size → possible database performance issue; escalate to Database Administration.
- Connection leaks recurring → code fix required; escalate to Backend Engineering.

---

## Scenario 2: PostgreSQL Connection Refused

### Problem

Services cannot connect to the PostgreSQL database.

### Symptoms

- Service logs show: `Connection refused`, `Connection timed out`, or `FATAL: database does not exist`.
- Service health endpoints return `DOWN` for the database component.
- All database-backed endpoints fail.

### Possible Causes

1. Database instance is down or restarting.
2. Security group misconfiguration blocks traffic from application pods.
3. Incorrect connection string (host, port, database name).
4. RDS failover in progress (Multi-AZ).

### Diagnostic Commands

Check RDS instance status:

```bash
aws rds describe-db-instances \
  --db-instance-identifier nexora-prod-db \
  --query 'DBInstances[0].{Status:DBInstanceStatus,Endpoint:Endpoint.Address}' \
  --output table
```

Test connectivity from a pod:

```bash
kubectl exec -n nexora-production deployment/order-service -- \
  nc -zv nexora-rds.cluster-xyz.ap-south-1.rds.amazonaws.com 5432
```

Check service logs:

```bash
kubectl logs -n nexora-production deployment/order-service --tail=100 | grep -i "connection refused\|fatal"
```

### Step-by-Step Resolution

1. Confirm RDS instance state is `available`.
2. If failover is in progress, wait for it to complete (typically 30–60 seconds).
3. Verify security group allows inbound port 5432 from the Kubernetes node security group.
4. Verify connection string in the service's Kubernetes secret/ExternalSecret.
5. Restart affected service pods after connectivity is restored.

### Expected Result

Service reconnects to the database; health endpoint returns `UP`.

### Escalation Conditions

- RDS instance unavailable for >10 minutes → escalate to Database Administration and AWS support.
- Recurring connection refused → possible network/security group issue; escalate to Platform Engineering.

---

## Scenario 3: Slow Queries

### Problem

Database queries take longer than expected, causing API latency.

### Symptoms

- API p99 latency >2 seconds.
- PostgreSQL `log_min_duration_statement` logs queries >1 second.
- High CPU on RDS instance.

### Possible Causes

1. Missing index on `tenant_id` or filtered columns.
2. Full table scan on large tables.
3. Unbounded queries without pagination.
4. Inefficient JOINs across large tables.

### Diagnostic Commands

Identify slow queries:

```sql
SELECT query, calls, total_exec_time, mean_exec_time, rows
FROM pg_stat_statements
ORDER BY mean_exec_time DESC
LIMIT 10;
```

Check index usage:

```sql
SELECT schemaname, tablename, indexname, idx_scan
FROM pg_stat_user_indexes
ORDER BY idx_scan ASC
LIMIT 10;
```

Explain a specific query:

```sql
EXPLAIN (ANALYZE, BUFFERS)
SELECT * FROM order_schema.orders
WHERE tenant_id = 'tenant_1001' AND status = 'PENDING'
ORDER BY created_at DESC
LIMIT 20;
```

### Step-by-Step Resolution

1. Add missing indexes based on `EXPLAIN` output (common: composite index on `tenant_id` + filtered column).
2. Review application code for unbounded queries; enforce pagination (`size` max 100).
3. Optimize JOINs; avoid `SELECT *`.
4. After index changes, monitor query latency for improvement.

Example index addition:

```sql
CREATE INDEX idx_orders_tenant_status_created ON order_schema.orders(tenant_id, status, created_at DESC);
```

### Expected Result

Query mean execution time decreases; API p99 latency returns to baseline (<500ms).

### Escalation Conditions

- Slow queries persist after indexing → possible schema or query redesign; escalate to Database Administration and Backend Engineering.

---

## Scenario 4: Deadlocks

### Problem

Two or more transactions block each other, causing PostgreSQL to abort one.

### Symptoms

- Service logs show `ERROR: deadlock detected` with PostgreSQL error code `40P01`.
- Transaction retries fail repeatedly.
- Occurs during concurrent payment processing or subscription renewals.

### Possible Causes

1. Concurrent updates to the same rows in different order.
2. `SERIALIZABLE` isolation level on financial transactions.
3. Batch jobs updating overlapping subscription records.

### Diagnostic Commands

Check recent deadlocks in PostgreSQL log:

```bash
# RDS PostgreSQL logs (via CloudWatch Logs Insights)
fields @timestamp, @message
| filter @message like /deadlock detected/
| sort @timestamp desc
| limit 20
```

### Step-by-Step Resolution

1. Identify the conflicting transactions and their access patterns.
2. Ensure consistent row access order (e.g., always update orders before payments).
3. Implement retry logic with exponential backoff (1s, 2s, 4s) in application code:

```java
@Retryable(
    value = { org.springframework.dao.CannotAcquireLockException.class },
    maxAttempts = 3,
    backoff = @Backoff(delay = 1000, multiplier = 2)
)
public Payment processPayment(PaymentRequest request) {
    // ...
}
```

4. If deadlocks are frequent, consider lowering isolation from `SERIALIZABLE` to `READ_COMMITTED` with explicit locking where needed.

### Expected Result

Deadlock rate drops below 1% of transactions; retries succeed.

### Escalation Conditions

- Deadlock rate >1% or transactions fail after 3 retries → escalate to Database Administration.

---

## Scenario 5: Failed Flyway Migrations

### Problem

A Flyway migration fails on service startup, preventing the service from coming up.

### Symptoms

- Service logs show: `Validate failed: detected applied migration not resolved locally` or migration SQL error.
- Service pod enters `CrashLoopBackOff`.
- New deployment blocked.

### Possible Causes

1. Migration file edited after application (checksum mismatch).
2. Migration SQL syntax error.
3. Migration depends on an object that doesn't exist.
4. Migration applied out of order across environments.

### Diagnostic Commands

Check Flyway status:

```bash
kubectl logs -n nexora-production deployment/order-service --tail=100 | grep -i "flyway\|migration\|validate"
```

Example illustrative log:

```json
{
  "timestamp": "2026-12-24T10:40:00Z",
  "level": "ERROR",
  "service": "order-service",
  "message": "Flyway migration validation failed",
  "correlationId": "deploy_999",
  "reason": "checksum mismatch for migration V3__create_orders_table.sql",
  "appliedVersion": "3",
  "resolvedVersion": null
}
```

### Step-by-Step Resolution

1. **Never edit an applied migration.** If a file was changed, revert it to the exact applied version.
2. For a failed SQL migration, review the error and create a corrective `V__` migration (forward fix).
3. If the migration cannot be fixed forward, restore the database from a pre-migration snapshot (DBA only).
4. Verify migration order: all services must apply migrations in version sequence.
5. Redeploy the service after the fix.

### Expected Result

Service starts successfully; Flyway reports all migrations applied.

### Escalation Conditions

- Production migration failure blocking deployment → escalate to Database Administration immediately.
- Data loss suspected → stop deployment; escalate to Database Administration and Engineering Management.

---

## Database Health Check

```bash
# Check service database health via actuator
curl -s https://api.nexora.example.com/api/v1/orders/../actuator/health/db | jq .
# (Direct actuator endpoints are internal; use Kubernetes instead)
kubectl logs -n nexora-production deployment/order-service --tail=50 | grep -i "db\|database\|hikari"
```

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-25 | Database Administration | Initial database troubleshooting |
| 1.1 | 2026-11-30 | Database Administration | Added deadlocks and Flyway scenarios |
| 1.2 | 2026-12-24 | Database Administration | Added diagnostic queries and health checks |