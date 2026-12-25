---
document_id: DOC-009
title: Coding Guidelines — Java Backend and Frontend
version: 1.2
last_updated: 2026-12-24
owner: Backend Engineering
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: coding
status: active
---

# Coding Guidelines — Java Backend and Frontend

## Purpose

Establish consistent coding standards across all Nexora Cloud services. These guidelines ensure readability, maintainability, security, and observability across the codebase.

## Scope

Applies to all Java backend services (Spring Boot 3.4.x, Java 21) and the TypeScript frontend (React, Vite). All engineers must follow these guidelines; violations are flagged in code review and by static analysis in CI.

## Java Backend Guidelines

### Language and Framework

- **Java version:** 21. Use language features such as sealed classes, pattern matching for switch, and records where appropriate.
- **Spring Boot:** 3.4.x. Use Spring Boot starters and auto-configuration; avoid manual bean configuration unless necessary.
- **Build tool:** Maven. All modules inherit from the parent POM.

### Package Structure

Each service follows the package convention `com.nexora.<service>.<layer>`. Layers:
- `controller` — REST controllers (thin, delegate to service layer)
- `service` — Business logic and transactions
- `repository` — Spring Data JPA repositories
- `entity` — JPA entities
- `dto` — Request/response DTOs (records preferred)
- `mapper` — Entity↔DTO mappers
- `config` — Spring configuration classes
- `security` — Security filters and configuration
- `kafka` — Kafka producers and consumers
- `exception` — Custom exceptions and `@ControllerAdvice`

### Naming Conventions

| Element | Convention | Example |
|---------|-----------|---------|
| Class | PascalCase | `OrderService`, `OrderCreatedEvent` |
| Interface | PascalCase | `OrderRepository`, `PaymentClient` |
| Method | camelCase | `createOrder`, `findByTenantId` |
| Variable | camelCase | `orderId`, `tenantId`, `correlationId` |
| Constant | UPPER_SNAKE_CASE | `MAX_RETRY_ATTEMPTS`, `CACHE_TTL_SECONDS` |
| Package | lowercase | `com.nexora.order.service` |
| DTO record | PascalCase | `OrderRequest`, `OrderResponse` |
| Entity | PascalCase + `Entity` suffix optional | `Order`, `OrderItem` |

### Tenant Isolation (Mandatory)

Every data access method must scope queries by `tenantId`. The `TenantContext` holds the current tenant ID from the JWT claim.

```java
// Correct: tenant-scoped query
public List<Order> findOrdersForTenant(String tenantId) {
    TenantContext.requireTenant(tenantId);
    return orderRepository.findByTenantId(tenantId);
}

// Incorrect: unscoped query (forbidden)
public List<Order> findAllOrders() {
    return orderRepository.findAll(); // NEVER DO THIS
}
```

The `TenantContext` is set by a Spring Security filter on each request. Controllers must not accept tenant ID from the request body for write operations; it must come from the JWT claim.

### Idempotency

State-changing endpoints (order creation, payment initiation) must accept an `Idempotency-Key` header. The service checks whether the key has been processed before executing.

```java
@PostMapping("/orders")
public ResponseEntity<OrderResponse> createOrder(
        @RequestHeader("Idempotency-Key") String idempotencyKey,
        @RequestBody OrderRequest request) {
    
    if (idempotencyRepository.existsByKey(idempotencyKey)) {
        return ResponseEntity.ok(idempotencyRepository.getResponse(idempotencyKey));
    }
    
    Order order = orderService.createOrder(request, idempotencyKey);
    idempotencyRepository.storeResponse(idempotencyKey, order);
    return ResponseEntity.ok(order);
}
```

### Error Handling

Use `@ControllerAdvice` to return the standard error format:

```json
{
  "timestamp": "2026-12-24T10:30:00Z",
  "status": 400,
  "error": "Bad Request",
  "code": "VALIDATION_ERROR",
  "message": "Request validation failed",
  "path": "/api/v1/orders",
  "correlationId": "req_123456"
}
```

Never return raw exception stack traces to clients. Log the full stack trace server-side and return a generic message with a correlation ID.

### Observability

Every controller method must:
- Accept and propagate a `X-Correlation-Id` header.
- Emit OpenTelemetry spans with service name, operation name, and tenant ID.
- Log structured JSON including `traceId`, `spanId`, `tenantId`, and `correlationId`.

Example log:

```json
{
  "timestamp": "2026-12-24T10:30:00.123Z",
  "level": "INFO",
  "service": "order-service",
  "traceId": "trace_abc123",
  "spanId": "span_def456",
  "tenantId": "tenant_1001",
  "correlationId": "req_789",
  "message": "Order created successfully",
  "orderId": "ord_50023"
}
```

### Validation

Use Hibernate Validator annotations on DTOs:

```java
public record OrderRequest(
    @NotNull @Size(min = 1, max = 50) String customerId,
    @NotNull @Size(min = 1) List<OrderItemRequest> items,
    @NotNull @Pattern(regexp = "^[A-Z]{3}$") String currency
) {}
```

### Transactions

Mark service methods that modify multiple entities with `@Transactional`. Use `Propagation.REQUIRED` (default). Set isolation level explicitly for financial operations:

```java
@Transactional(isolation = Isolation.SERIALIZABLE)
public Payment processPayment(PaymentRequest request) {
    // ...
}
```

### What to Avoid

- Do not expose JPA entities directly in API responses; always map to DTOs.
- Do not hardcode tenant IDs, secrets, or endpoint URLs.
- Do not use `Optional.get()` without checking `isPresent()`.
- Do not catch `Exception` broadly and swallow it.
- Do not store passwords in plain text or reversible encryption.

## TypeScript Frontend Guidelines

### Language and Framework

- **TypeScript:** Strict mode enabled (`"strict": true` in `tsconfig.json`).
- **React:** Functional components with hooks. No class components.
- **Build tool:** Vite.

### Naming Conventions

| Element | Convention | Example |
|---------|-----------|---------|
| Component | PascalCase | `OrderForm`, `UserList` |
| Hook | camelCase + `use` prefix | `useOrders`, `useAuth` |
| Service/API | camelCase | `orderApi`, `authService` |
| Type/Interface | PascalCase | `Order`, `UserProfile` |
| Constant | UPPER_SNAKE_CASE | `API_BASE_URL`, `MAX_RETRY` |
| File component | PascalCase | `OrderForm.tsx` |
| File hook | camelCase | `useAuth.ts` |

### API Calls

All API calls go through typed service modules under `src/services/`. Use `axios` with interceptors for:
- Attaching the JWT `Authorization: Bearer <token>` header.
- Attaching `X-Correlation-Id` on every request.
- Handling 401 responses by attempting refresh token flow.

Example:

```typescript
export const orderApi = {
  createOrder: async (body: OrderRequest): Promise<OrderResponse> => {
    const response = await apiClient.post('/api/v1/orders', body, {
      headers: {
        'Idempotency-Key': crypto.randomUUID(),
      },
    });
    return response.data;
  },
};
```

### Role-Based UI Rendering

Read user roles from the JWT and conditionally render UI elements:

```tsx
const { user } = useAuth();
return (
  <div>
    {user.roles.includes('ADMIN') && <AdminButton />}
    <OrderButton />
  </div>
);
```

Never rely solely on frontend role checks for security; backend enforces authorization.

## Static Analysis and Formatting

- **Java:** Checkstyle and SpotBugs run in CI. Formatting follows Google Java Style.
- **TypeScript:** ESLint with TypeScript rules and Prettier formatting.
- **Threshold:** CI fails on any new high-severity finding.

## Related Documents

- `onboarding/pull-request-guidelines.md` — Pull request workflow
- `company/engineering-processes.md` — SDLC and code review
- `architecture/authentication-architecture.md` — JWT and tenant context
- `security/role-based-access-control.md` — RBAC model

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-25 | Backend Engineering | Initial Java coding guidelines |
| 1.1 | 2026-11-20 | Frontend Engineering | Added TypeScript/frontend guidelines |
| 1.2 | 2026-12-24 | Backend Engineering | Added tenant isolation and idempotency rules |