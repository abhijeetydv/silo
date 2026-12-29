package com.abhijeetydv.silobackend.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Locale;
import java.util.Optional;

/**
 * Issues and verifies stateless HS256 JWTs carrying the user's email, role name, and tokenVersion.
 */
@Service
public class JwtService {

    private static final String ROLE_CLAIM = "role";
    private static final String TOKEN_VERSION_CLAIM = "tokenVersion";
    private static final String RESTRICTED_CLAIM = "restricted";

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms:86400000}") long expirationMs) {
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public String generateToken(String email, String role) {
        return generateToken(email, role, 0);
    }

    public String generateToken(String email, String role, int tokenVersion) {
        return generateToken(email, role, tokenVersion, false);
    }

    public String generateToken(String email, String role, int tokenVersion, boolean restricted) {
        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException("Role is required to issue a JWT");
        }
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);
        return Jwts.builder()
                .subject(email)
                .claim(ROLE_CLAIM, role.trim().toUpperCase(Locale.ROOT))
                .claim(TOKEN_VERSION_CLAIM, tokenVersion)
                .claim(RESTRICTED_CLAIM, restricted)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(signingKey)
                .compact();
    }

    public Optional<JwtPrincipal> parseToken(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String email = claims.getSubject();
            String roleName = claims.get(ROLE_CLAIM, String.class);
            Number versionNum = claims.get(TOKEN_VERSION_CLAIM, Number.class);
            Boolean restrictedClaim = claims.get(RESTRICTED_CLAIM, Boolean.class);
            boolean restricted = Boolean.TRUE.equals(restrictedClaim);
            if (email == null || roleName == null || roleName.isBlank()
                    || versionNum == null || versionNum.intValue() < 0) {
                return Optional.empty();
            }
            return Optional.of(new JwtPrincipal(
                    email,
                    roleName.trim().toUpperCase(Locale.ROOT),
                    versionNum.intValue(),
                    restricted));
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public record JwtPrincipal(String email, String role, int tokenVersion, boolean restricted) {
        public JwtPrincipal(String email, String role) {
            this(email, role, 0, false);
        }

        public JwtPrincipal(String email, String role, int tokenVersion) {
            this(email, role, tokenVersion, false);
        }
    }
}
