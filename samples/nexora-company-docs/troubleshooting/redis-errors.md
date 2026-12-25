---
document_id: DOC-032
title: Redis Errors — Troubleshooting Guide
version: 1.1
last_updated: 2026-12-24
owner: Platform / Infrastructure Engineering
classification: CONFIDENTIAL
allowed_roles:
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: troubleshooting
status: active
---

# Redis Errors — Troubleshooting Guide

## Purpose

Provide step-by-step troubleshooting for Redis failures in Nexora Cloud. Covers connection timeouts, cache misses, stale values, memory pressure, and unavailability. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

## Redis Usage in Nexora Cloud

Redis is used as a distributed cache (cache-aside pattern) and for token revocation/rate-limit tracking:

| Key Prefix | Owner | TTL | Purpose |
|------------|-------|-----|---------|
| `nexora:auth:token:*` | Authentication Service | 15 min | Validated access token cache |
| `nexora:auth:refresh:*` | Authentication Service | 7 days | Refresh token tracking |
| `nexora:user:profile:*` | User Service | 300s | User profile cache |
| `nexora:tenant:config:*` | User Service | 600s | Tenant config cache |
| `nexora:order:*` | Order Service | 60–120s | Order details cache |
| `nexora:payment:*` | Payment Service | 300s / 24h | Payment status, idempotency |
| `nexora:subscription:*` | Subscription Service | 300–600s | Subscription cache |

Deployment: Amazon ElastiCache for Redis 7, cluster mode enabled, in private subnets.

## Scenario 1: Redis Connection Timeout

### Problem

Services cannot connect to Redis within the configured timeout.

### Symptoms

- Service logs show: `Redis connection timed out` or `Could not get a resource from the pool`.
- Cache-related operations fail or fall back to database.
- Increased database load (cache misses become direct DB queries).

### Possible Causes

1. ElastiCache cluster is unhealthy or undergoing failover.
2. Security group blocks traffic from application pods to Redis port 6379.
3. Client connection pool exhausted.
4. DNS resolution failure for the Redis endpoint.

### Diagnostic Commands

Check ElastiCache cluster status:

```bash
aws elasticache describe-cache-clusters \
  --cache-cluster-id nexora-prod-redis \
  --query 'CacheClusters[0].{CacheStatus:CacheStatus,NodeType:CacheNodeType}' \
  --output table
```

Test connectivity from a pod:

```bash
kubectl exec -n nexora-production deployment/order-service -- \
  nc -zv nexora-prod-redis.abc123.cache.amazonaws.com 6379
```

Check service logs:

```bash
kubectl logs -n nexora-production deployment/order-service --tail=100 | grep -i "redis\|timeout\|connection"
```

Example illustrative log:

```json
{
  "timestamp": "2026-12-24T10:30:00Z",
  "level": "ERROR",
  "service": "order-service",
  "message": "Redis connection timed out",
  "correlationId": "req_123456",
  "cacheKey": "nexora:order:ord_50023",
  "retryAttempt": 3
}
```

### Step-by-Step Resolution

1. Confirm ElastiCache cluster state is `available`.
2. If failover is in progress, wait for promotion of the replica (typically 30–60 seconds).
3. Verify security group allows inbound port 6379 from Kubernetes node security group.
4. Verify Redis endpoint in service configuration.
5. Restart affected service pods after connectivity is restored.

### Expected Result

Services reconnect to Redis; cache operations succeed; database load returns to baseline.

### Escalation Conditions

- Redis unavailable for >10 minutes → escalate to Platform Engineering.
- Recurring timeouts → possible network or client pool misconfiguration.

---

## Scenario 2: Cache Misses (High Database Load)

### Problem

A high rate of cache misses causes services to query PostgreSQL directly, increasing database load.

### Symptoms

- Cache hit ratio drops below normal (e.g., <80%).
- Database query volume spikes.
- API latency increases for cached endpoints.

### Possible Causes

1. Cache TTL too short (keys expire before reuse).
2. Cache key format changed (old keys not found).
3. Cache was flushed or restarted (cold cache).
4. Key pattern mismatch between writer and reader.

### Diagnostic Commands

Check cache hit ratio via CloudWatch:

```bash
# CloudWatch metric: ElastiCache CacheHitRatio
aws cloudwatch get-metric-statistics \
  --namespace AWS/ElastiCache \
  --metric-name CacheHitRatio \
  --dimensions Name=CacheClusterId,Value=nexora-prod-redis \
  --start-time 2026-12-24T09:00:00Z \
  --end-time 2026-12-24T10:00:00Z \
  --period 300 --statistics Average
```

Check Redis keys:

```bash
kubectl exec -n nexora-production redis-master -- \
  redis-cli KEYS "nexora:order:*" | head -20
```

### Step-by-Step Resolution

1. Confirm the cache key format matches between writer and reader services.
2. Review TTL values; increase if keys expire too quickly for the access pattern.
3. If cache was restarted, allow time for warm-up; traffic will temporarily hit the database.
4. Add pre-warming for critical keys on service startup (if not already implemented).

### Expected Result

Cache hit ratio returns to >90%; database load normalizes.

### Escalation Conditions

- Cache miss rate >50% for >30 minutes → possible application bug in cache key logic; escalate to Backend Engineering.

---

## Scenario 3: Stale Cache Values

### Problem

Cached data does not reflect the current database state.

### Symptoms

- User sees outdated order status or profile data.
- `GET` returns stale data while `PUT`/`PATCH` succeeded.
- Cache invalidation not triggered after writes.

### Possible Causes

1. Write path does not invalidate or update the cache (cache-aside not followed).
2. TTL too long for rapidly changing data.
3. Race condition: cache updated before database commit.

### Diagnostic Steps

1. Compare database value vs. cached value for the same key:

```bash
# Get cached value
kubectl exec -n nexora-production redis-master -- \
  redis-cli GET "nexora:order:ord_50023"

# Query database value (via psql, DBA only)
SELECT * FROM order_schema.orders WHERE order_id = 'ord_50023';
```

2. Review the service code path for the write operation to confirm cache invalidation.

### Step-by-Step Resolution

1. Ensure every write (create/update/delete) invalidates or updates the corresponding cache key:

```java
@CacheEvict(value = "orders", key = "#orderId")
public void updateOrder(UUID orderId, OrderUpdateRequest request) {
    orderRepository.save(...);
    // cache entry evicted after successful DB write
}
```

2. For short-lived data, reduce TTL (e.g., order details from 120s to 30s).
3. Use write-through or cache-update pattern for strongly consistent data.

### Expected Result

Subsequent reads return current data; stale value reports cease.

### Escalation Conditions

- Stale data causes financial discrepancies (payment/subscription) → escalate to Backend Engineering and Security Engineering.

---

## Scenario 4: Redis Memory Pressure

### Problem

Redis memory usage approaches the configured maxmemory limit, triggering evictions.

### Symptoms

- ElastiCache `EngineCPUUtilization` high.
- `EvictedKeys` metric increasing.
- Keys expiring before TTL due to `maxmemory-policy` eviction.

### Possible Causes

1. Too many keys cached (unbounded cache growth).
2. Values larger than expected (e.g., caching large JSON objects).
3. `maxmemory` set too low for the workload.

### Diagnostic Commands

Check Redis memory stats:

```bash
kubectl exec -n nexora-production redis-master -- \
  redis-cli INFO memory | grep -E "used_memory_human|maxmemory_human|evicted_keys"
```

Count keys by pattern:

```bash
kubectl exec -n nexora-production redis-master -- \
  redis-cli --scan --pattern "nexora:order:*" | wc -l
```

### Step-by-Step Resolution

1. Review cache key patterns for unbounded growth (e.g., caching per-request keys without TTL).
2. Ensure all keys have TTL set.
3. Increase ElastiCache node size if memory pressure is legitimate.
4. Adjust `maxmemory-policy` to `allkeys-lru` (least-recently-used eviction) if appropriate.

### Expected Result

Memory usage stabilizes below 80% of maxmemory; evictions stop.

### Escalation Conditions

- Memory pressure persists after right-sizing → possible cache design issue; escalate to Platform Engineering and Backend Engineering.

---

## Scenario 5: Redis Unavailable (Failover)

### Problem

The Redis primary node fails and a replica is promoted.

### Symptoms

- Brief write failures (seconds) during failover.
- Read operations may return stale data from a lagging replica.
- Services log connection errors then recover.

### Possible Causes

1. Primary node hardware failure.
2. Planned maintenance.
3. Network partition.

### Step-by-Step Resolution

1. Confirm failover completed via ElastiCache console or CLI.
2. Verify services reconnected to the new primary endpoint.
3. If using a cluster endpoint (recommended), clients automatically follow topology changes.
4. Monitor cache hit ratio and error rates for 15 minutes post-failover.

### Expected Result

Services recover automatically within 1–2 minutes; no data loss (Redis used as cache only).

### Escalation Conditions

- Failover does not complete within 5 minutes → escalate to Platform Engineering.

---

## Redis Health Check

```bash
kubectl exec -n nexora-production redis-master -- redis-cli PING
# Expected: PONG
```

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-30 | Platform Engineering | Initial Redis troubleshooting |
| 1.1 | 2026-12-24 | Platform Engineering | Added cache key table and memory pressure scenario |