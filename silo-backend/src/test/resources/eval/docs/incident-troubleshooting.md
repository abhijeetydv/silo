<!-- role: BACKEND -->
## Kafka Consumer Lag
TOPIC_KAFKA_LAG: Inspect consumer group offsets with kafka-consumer-groups.sh and rebalance partitions if lag exceeds 10,000 messages.

<!-- role: BACKEND -->
## Redis Connection Errors
TOPIC_REDIS_ERRORS: Tune Lettuce connection pool max-active settings and verify maxmemory-policy is set to allkeys-lru.

<!-- role: BACKEND -->
## Service Ownership Notice
TOPIC_SERVICE_OWNERSHIP: Note that legacy docs listed Team Alpha as orders-service owner, whereas the authoritative owner is Platform Core.

<!-- role: ADMIN -->
## Emergency DB Recovery
TOPIC_EMERGENCY_DB: Restore point-in-time PostgreSQL state from the encrypted S3 WAL archive into a clean standby cluster.
