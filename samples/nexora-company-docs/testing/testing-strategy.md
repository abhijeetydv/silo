---
document_id: DOC-041
title: Testing Strategy
version: 1.1
last_updated: 2026-12-24
owner: QA / Test Engineering
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: testing
status: active
---

# Testing Strategy

## Purpose

Define Nexora Cloud's testing strategy, including test levels, types, tools, environments, and quality gates. This document applies to all services and is accessible to INTERN, BACKEND, and ADMIN roles.

## Test Levels

| Level | Scope | Tools | Run In | Frequency |
|-------|-------|-------|--------|-----------|
| Unit | Individual classes/methods | JUnit 5, Mockito | CI (every PR) | Every commit |
| Integration | Service + database/kafka | JUnit 5, Testcontainers | CI (every PR) | Every commit |
| Contract | API request/response | REST Assured, Spring Cloud Contract | CI | Every commit |
| End-to-end | Full user flow | Playwright (frontend) | Staging | Before release |
| Performance | Load and stress | k6 (example tool) | Staging | Before major release |
| Security | SAST, dependency scan | Snyk, OWASP Dependency-Check | CI + daily | Daily |

## Unit Testing

- **Framework:** JUnit 5 (Jupiter), Mockito for mocking.
- **Coverage target:** 80% class coverage per service.
- **What to test:** Business logic in service layer, mappers, validators, exception handling.
- **What NOT to test:** Simple getters/setters, Spring auto-configuration.

Example unit test:

```java
@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock private OrderRepository orderRepository;
    @Mock private TenantContext tenantContext;

    @InjectMocks private OrderService orderService;

    @Test
    void createOrder_shouldSetTenantId() {
        when(tenantContext.requireTenant()).thenReturn(UUID.fromString("tenant_1001"));
        OrderRequest request = new OrderRequest("cus_1", List.of(), "INR");
        Order order = orderService.createOrder(request);
        assertEquals("tenant_1001", order.getTenantId().toString());
        verify(orderRepository).save(any(Order.class));
    }
}
```

## Integration Testing

- **Framework:** JUnit 5, Spring Boot Test, Testcontainers.
- **Infrastructure:** Testcontainers spins up PostgreSQL, Redis, Kafka in Docker.
- **Scope:** Full service with real database and message broker; tests REST endpoints and Kafka consumers.
- **See also:** `testing/integration-testing.md`.

Example integration test annotation:

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class OrderServiceIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Container
    static KafkaContainer kafka = new KafkaContainer("confluentinc/cp-kafka:7.5.0");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }
}
```

## Contract Testing

- Ensures API contracts between services remain compatible.
- Consumer-driven contracts for Order → Payment and Order → Notification.
- Verified in CI before merge.

## End-to-End Testing

- **Framework:** Playwright with TypeScript.
- **Scope:** Critical user flows: login, create order, make payment, view subscription.
- **Environment:** Staging.
- **Run:** Before every production release.

## Performance Testing

- **Tool:** k6 (example).
- **Scenarios:** 
  - 100 concurrent users creating orders.
  - 50 concurrent payments.
  - Checkout flow under load.
- **Thresholds:** p95 latency < 500ms, error rate < 1%.
- **Environment:** Staging (production-like).

## Security Testing

- **SAST:** Static analysis in CI (SpotBugs, Checkstyle, ESLint).
- **Dependency scan:** OWASP Dependency-Check, Snyk (example tools).
- **Container scan:** Trivy (example tool) on Docker images.
- **Penetration testing:** Quarterly, by third party.

## Test Data Management

- **Unit tests:** Use in-memory objects and mocks.
- **Integration tests:** Testcontainers with fresh database per test class; `@Transactional` rollback.
- **Seed data:** Minimal seed data for tenants, users, plans in test databases.
- **No production data** is ever used in test environments.

## Quality Gates

CI fails if any of the following occur:

- Unit test failure.
- Integration test failure.
- New high-severity static analysis finding.
- Code coverage drops below threshold (80%).
- Frontend type check failure.
- Docker image build failure.

## Test Environments

| Environment | Purpose | Test Types |
|-------------|---------|------------|
| dev | Developer integration | Unit, integration |
| CI (GitHub Actions) | PR validation | Unit, integration, contract, SAST |
| staging | Pre-production validation | E2E, performance, security |
| production | Live traffic | Synthetic monitoring (read-only) |

## Related Documents

- `testing/integration-testing.md` — Detailed integration testing guide
- `onboarding/pull-request-guidelines.md` — PR workflow including testing requirements
- `company/engineering-processes.md` — SDLC and CI validation

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-25 | QA / Test Engineering | Initial testing strategy |
| 1.1 | 2026-12-24 | QA / Test Engineering | Added test environments and quality gates |