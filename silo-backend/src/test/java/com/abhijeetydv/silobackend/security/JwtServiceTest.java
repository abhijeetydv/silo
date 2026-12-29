package com.abhijeetydv.silobackend.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    private static final String TEST_SECRET = "silo-test-jwt-secret-key-at-least-32-bytes-long";

    private final JwtService jwtService = new JwtService(TEST_SECRET, 60_000L);

    @Test
    void generatesAndParsesValidToken() {
        String token = jwtService.generateToken("intern@silo.dev", "INTERN");

        var parsed = jwtService.parseToken(token);
        assertTrue(parsed.isPresent());
        assertEquals("intern@silo.dev", parsed.get().email());
        assertEquals("INTERN", parsed.get().role());
    }

    @Test
    void rejectsTamperedOrExpiredTokens() {
        String token = jwtService.generateToken("admin@silo.dev", "ADMIN");
        assertTrue(jwtService.parseToken(token + "tamper").isEmpty());
        assertTrue(jwtService.parseToken("not.a.jwt").isEmpty());

        JwtService expiredService = new JwtService(TEST_SECRET, -1_000L);
        String expired = expiredService.generateToken("admin@silo.dev", "ADMIN");
        assertTrue(jwtService.parseToken(expired).isEmpty());
    }
}
