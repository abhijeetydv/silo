---
document_id: DOC-042
title: Integration Testing Guide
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

# Integration Testing Guide

## Purpose

Provide detailed guidance on writing and running integration tests for Nexora Cloud services. Covers Testcontainers setup, database testing, Kafka testing, REST API testing, and tenant isolation verification. This document is accessible to INTERN, BACKEND, and ADMIN roles.

## Overview

Integration tests verify that a service works correctly with its real infrastructure (PostgreSQL, Redis, Kafka) and that REST endpoints behave as expected. Tests run in CI on every pull request.

## Testcontainers Setup

Each service module includes Testcontainers dependencies in its `pom.xml`:

```xml
<dependency>
    <groupId>org.testcontainers</groupId>
    <artifactId>junit-jupiter</artifactId>
    <scope>test</scope>
</dependency>
<dependency>
    <groupId>org.testcontainers</groupId>
    <artifactId>postgresql</artifactId>
    <scope>test</scope>
</dependency>
<dependency>
    <groupId>org.testcontainers</groupId>
    <artifactId>kafka</artifactId>
    <scope>test</scope>
</dependency>
```

## Base Integration Test Class

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
abstract class AbstractIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16")
        .withDatabaseName("nexora_test")
        .withUsername("nexora_test")
        .withPassword("nexora_test_password");

    @Container
    static KafkaContainer kafka = new KafkaContainer("confluentinc/cp-kafka:7.5.0");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }
}
```

> The password above is a fictional test-only value.

## Testing REST Endpoints

Use `TestRestTemplate` or `WebTestClient` to call endpoints:

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class OrderControllerIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void createOrder_returnsCreated() {
        // Given
        String jwt = TestAuthHelper.generateTestToken("tenant_1001", List.of("USER"));
        OrderRequest request = new OrderRequest("cus_1", 
            List.of(new OrderItemRequest("prod_1", 2, 599.00)), "INR");

        // When
        ResponseEntity<OrderResponse> response = restTemplate
            .withBasicAuth("user", "pass") // or bearer token
            .postForEntity("/api/v1/orders", request, OrderResponse.class);

        // Then
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertNotNull(response.getBody().getOrderId());
        assertEquals(OrderStatus.PENDING, response.getBody().getStatus());
    }
}
```

## Testing Tenant Isolation

Integration tests must verify that one tenant cannot access another tenant's data:

```java
@Test
void getOrder_tenantIsolation_returnsNotFound() {
    // Given: an order belonging to tenant_1001
    UUID orderId = createOrderForTenant("tenant_1001");

    // When: a user from tenant_1002 tries to access it
    String jwt = TestAuthHelper.generateTestToken("tenant_1002", List.of("USER"));

    // Then: 404 Not Found (tenant isolation)
    ResponseEntity<OrderResponse> response = restTemplate
        .exchange("/api/v1/orders/" + orderId, HttpMethod.GET,
            createHttpEntity(jwt), OrderResponse.class);

    assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
}
```

## Testing Kafka Consumers

Use Testcontainers Kafka and send test messages:

```java
@Test
void handleOrderCreated_updatesOrderStatus() throws Exception {
    // Given
    String orderId = "ord_test_1";
    OrderCreatedEvent event = new OrderCreatedEvent();
    event.setOrderId(orderId);
    event.setTenantId("tenant_1001");
    event.setStatus("PENDING");

    // When: publish event to Kafka
    kafkaTemplate.send("order.created", orderId, event);
    kafkaTemplate.flush();

    // Then: order status updated in database
    // Use Awaitility to wait for asynchronous processing
    await().atMost(Duration.ofSeconds(10))
        .until(() -> orderRepository.findById(UUID.fromString(orderId))
            .map(Order::getStatus)
            .equals(OrderStatus.CONFIRMED));
}
```

## Testing Idempotency

Verify that duplicate requests with the same idempotency key return the same result:

```java
@Test
void createOrder_sameIdempotencyKey_returnsSameResult() {
    // Given
    String idempotencyKey = "idem_test_001";
    OrderRequest request = new OrderRequest(...);

    // When: create order twice with same key
    ResponseEntity<OrderResponse> first = createOrder(request, idempotencyKey);
    ResponseEntity<OrderResponse> second = createOrder(request, idempotencyKey);

    // Then: both return same order ID
    assertEquals(first.getBody().getOrderId(), second.getBody().getOrderId());
    assertEquals(HttpStatus.CREATED, first.getStatusCode());
    assertEquals(HttpStatus.CREATED, second.getStatusCode());
}
```

## Test Data Isolation

- Each test class gets a fresh PostgreSQL container (Testcontainers starts a new container per class by default).
- Use `@Transactional` on test methods to roll back changes after each test.
- Avoid shared state between tests.
- Use unique tenant IDs and order IDs per test to avoid collisions.

## Running Integration Tests

```bash
# Run all integration tests for a service
cd services/order-service
./mvnw verify -Pintegration-test

# Run a single test class
./mvnw verify -Pintegration-test -Dtest=OrderControllerIntegrationTest

# Run with test reports
./mvnw verify -Pintegration-test -DsuiteXmlFile=testng.xml
```

Integration tests are bound to the `integration-test` Maven profile and are separate from unit tests (`mvn test`).

## Common Issues

| Issue | Resolution |
|-------|------------|
| Testcontainers fails to start Docker | Ensure Docker daemon is running |
| Port conflicts | Testcontainers uses random ports; check host port mapping |
| Flaky Kafka tests | Use Awaitility with appropriate timeout |
| Database state leaking between tests | Use `@Transactional` and unique data per test |
| Slow test startup | Reuse containers across test class with `shared = true` |

## Related Documents

- `testing/testing-strategy.md` — Overall testing strategy
- `api/order-api.md` — Order API contract being tested
- `architecture/event-driven-architecture.md` — Kafka events

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-30 | QA / Test Engineering | Initial integration testing guide |
| 1.1 | 2026-12-24 | QA / Test Engineering | Added tenant isolation and idempotency testing |