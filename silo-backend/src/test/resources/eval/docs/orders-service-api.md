<!-- role: INTERN -->
## Orders API Overview
TOPIC_ORDERS_API: GET /api/v1/orders returns paginated order summaries with default page size 20 and max page size 100.

<!-- role: BACKEND -->
## Long Deployment Runbook
TOPIC_LONG_DEPLOY PHASE_ONE_CANARY: Begin deployment by verifying database schema compatibility, running Flyway dry-run checks, confirming connection pool limits, and deploying the canary pod to 5 percent of staging traffic while monitoring p95 latency and error rates across all upstream order consumers.
Validate every downstream webhook retry queue, inspect dead-letter topics for stalled messages, verify idempotency keys on order creation endpoints, and confirm that circuit breakers remain closed under synthetic load tests before advancing the rollout stage.
Ensure all container health probes report ready for at least ten minutes, verify JVM heap allocation and GC pause metrics stay within budget, confirm TLS certificates on internal service meshes are valid, and archive the pre-deployment snapshot ID in the release ticket.
Ensure all container health probes report ready for at least ten minutes, verify JVM heap allocation and GC pause metrics stay within budget, confirm TLS certificates on internal service meshes are valid, and archive the pre-deployment snapshot ID in the release ticket.
Ensure all container health probes report ready for at least ten minutes, verify JVM heap allocation and GC pause metrics stay within budget, confirm TLS certificates on internal service meshes are valid, and archive the pre-deployment snapshot ID in the release ticket.
Ensure all container health probes report ready for at least ten minutes, verify JVM heap allocation and GC pause metrics stay within budget, confirm TLS certificates on internal service meshes are valid, and archive the pre-deployment snapshot ID in the release ticket.
Ensure all container health probes report ready for at least ten minutes, verify JVM heap allocation and GC pause metrics stay within budget, confirm TLS certificates on internal service meshes are valid, and archive the pre-deployment snapshot ID in the release ticket.
Ensure all container health probes report ready for at least ten minutes, verify JVM heap allocation and GC pause metrics stay within budget, confirm TLS certificates on internal service meshes are valid, and archive the pre-deployment snapshot ID in the release ticket.
Ensure all container health probes report ready for at least ten minutes, verify JVM heap allocation and GC pause metrics stay within budget, confirm TLS certificates on internal service meshes are valid, and archive the pre-deployment snapshot ID in the release ticket.
Ensure all container health probes report ready for at least ten minutes, verify JVM heap allocation and GC pause metrics stay within budget, confirm TLS certificates on internal service meshes are valid, and archive the pre-deployment snapshot ID in the release ticket.
Ensure all container health probes report ready for at least ten minutes, verify JVM heap allocation and GC pause metrics stay within budget, confirm TLS certificates on internal service meshes are valid, and archive the pre-deployment snapshot ID in the release ticket.
TOPIC_LONG_DEPLOY PHASE_TWO_CUTOVER: Promote the canary release to 100 percent production traffic, verify zero 5xx spikes for fifteen minutes, update the deployment status in the release registry, and notify the on-call channel.

<!-- role: ADMIN -->
## Production Failover
TOPIC_PROD_FAILOVER: Promote the standby PostgreSQL read replica and update Route53 weighted DNS records to route traffic to the failover region.
