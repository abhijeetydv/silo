package com.abhijeetydv.silobackend.service;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemporaryPasswordGeneratorTest {

    private static final String AMBIGUOUS = "0Oo1lI|";

    private final TemporaryPasswordGenerator generator = new TemporaryPasswordGenerator();

    @Test
    void generatesUnambiguous16CharPasswordsSatisfyingPolicy() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            String pwd = generator.generate();
            assertEquals(16, pwd.length());
            assertDoesNotThrow(() -> PasswordPolicy.validate(pwd));
            for (char c : AMBIGUOUS.toCharArray()) {
                assertTrue(pwd.indexOf(c) < 0, "Password should not contain ambiguous char: " + c);
            }
            seen.add(pwd);
        }
        assertEquals(50, seen.size());
    }

    @Test
    void passwordPolicyEnforcesAllRules() {
        assertDoesNotThrow(() -> PasswordPolicy.validate("ValidPass#1"));
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.validate(null));
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.validate("Short#1"));
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.validate("A".repeat(101) + "a1#"));
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.validate("lowercaseonly1#"));
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.validate("UPPERCASEONLY1#"));
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.validate("NoDigitsHere#"));
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.validate("NoSpecialChar1"));
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.validate("Has Space1#A"));
    }
}
