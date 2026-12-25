---
document_id: DOC-027
title: JWT Security — Implementation, Signing, and Rotation
version: 1.2
last_updated: 2026-12-24
owner: Security Engineering
classification: CONFIDENTIAL
allowed_roles:
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: security
status: active
---

# JWT Security — Implementation, Signing, and Rotation

## Purpose

Describe the JWT implementation details for Nexora Cloud, including signing algorithm, key management, token validation, revocation, and key rotation. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

## Signing Algorithm

- **Algorithm:** RS256 (RSA Signature with SHA-256)
- **Key size:** 2048-bit RSA
- **Key ID (`kid`):** `nexora-auth-v1` (rotated version `nexora-auth-v2` planned)
- **Private key:** Held only by the Authentication Service; stored in AWS Secrets Manager
- **Public key:** Distributed to all services for token verification

> **Note:** Actual key values are never documented. Configuration examples use placeholder references such as `nexora-jwt-signing-key-v1`.

## Token Configuration

| Parameter | Value |
|-----------|-------|
| Access token lifetime | 15 minutes (900 seconds) |
| Refresh token lifetime | 7 days |
| Issuer (`iss`) | `https://auth.nexora.example.com` |
| Audience (`aud`) | `nexora-cloud` |
| Token type | `Bearer` |

## JWT Claims

Standard and custom claims included in access tokens:

| Claim | Type | Description |
|-------|------|-------------|
| `sub` | String | User ID (UUID) |
| `iss` | String | Issuer URL |
| `aud` | String | Audience |
| `exp` | Number | Expiration (Unix epoch seconds) |
| `iat` | Number | Issued at (Unix epoch seconds) |
| `jti` | String | Unique JWT ID (for revocation) |
| `tenant_id` | String | Tenant UUID |
| `roles` | Array[String] | User roles |
| `permissions` | Array[String] | Granular permissions |
| `scope` | String | OAuth2 scopes |

## Token Validation

Services validate JWTs locally using the public key:

1. Extract token from `Authorization: Bearer <token>` header.
2. Verify RS256 signature using the configured public key (matched by `kid`).
3. Validate `iss` equals `https://auth.nexora.example.com`.
4. Validate `aud` equals `nexora-cloud`.
5. Validate `exp` is in the future.
6. Check revocation list in Redis (`nexora:auth:token:<jtiHash>`).
7. Extract `tenant_id`, `roles`, `permissions` for authorization.

Validation results are cached in Redis for 15 minutes under key `nexora:auth:token:<tokenHash>`.

## Revocation

### Access Token Revocation

Access tokens are short-lived (15 minutes). Revocation is achieved via a Redis blocklist:
- On logout, the `jti` is added to Redis with TTL equal to the remaining token lifetime.
- Services check the blocklist during validation (cached for 15 min).

### Refresh Token Revocation

Refresh tokens are stored in the `refresh_tokens` PostgreSQL table:
- On logout, the refresh token row is marked `revoked = true`.
- Token refresh requests check the `revoked` flag.

### Password Reset Token Revocation

Password reset tokens are single-use and invalidated after:
- Successful password reset.
- 1-hour expiry.

## Key Rotation

### Signing Key Rotation Plan

1. Generate a new RSA key pair (`nexora-auth-v2`).
2. Store the new private key in AWS Secrets Manager.
3. Deploy the Authentication Service with both v1 (for verification) and v2 (for signing) public keys.
4. All newly issued tokens use `kid: nexora-auth-v2`.
5. Services validate tokens using the `kid` to select the correct public key.
6. After all v1 tokens expire (15 minutes), retire the v1 key.

Rotation is performed by Security Engineering with no downtime.

## Implementation (Spring Security)

```java
@Configuration
public class JwtSecurityConfig {
    
    @Bean
    public JwtDecoder jwtDecoder(@Value("${nexora.jwt.public-key}") RSAPublicKey publicKey) {
        NimbusJwtDecoder jwtDecoder = NimbusJwtDecoder.withPublicKey(publicKey).build();
        OAuth2TokenValidator<Jwt> issuerValidator = new IssuerValidator("https://auth.nexora.example.com");
        OAuth2TokenValidator<Jwt> audienceValidator = new AudienceValidator("nexora-cloud");
        JwtValidators.createDefault() // ...
        return jwtDecoder;
    }
}
```

Application properties (fictional example values):

```yaml
nexora:
  jwt:
    issuer: https://auth.nexora.example.com
    audience: nexora-cloud
    access-token-ttl-seconds: 900
    refresh-token-ttl-days: 7
    public-key: ${JWT_PUBLIC_KEY:}  # injected from AWS Secrets Manager
```

> The private key is never configured in application properties; it is used only inside the Authentication Service.

## Security Considerations

- JWTs contain no PII (no email, no name).
- `tenant_id` in the JWT is authoritative for tenant isolation; clients cannot override it.
- Stolen access tokens are valid for up to 15 minutes; refresh token theft is mitigated by hash storage and revocation.
- Key rotation is planned annually or upon suspected compromise.
- All JWT-related errors are logged without exposing token contents.

## Related Documents

- `architecture/authentication-architecture.md` — Authentication architecture
- `api/authentication-api.md` — Authentication API
- `security/role-based-access-control.md` — RBAC model
- `security/secrets-management.md` — Secrets storage (RESTRICTED)

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-05 | Security Engineering | Initial JWT security |
| 1.1 | 2026-11-10 | Security Engineering | Added revocation and validation details |
| 1.2 | 2026-12-24 | Security Engineering | Added key rotation plan and Spring Security config |