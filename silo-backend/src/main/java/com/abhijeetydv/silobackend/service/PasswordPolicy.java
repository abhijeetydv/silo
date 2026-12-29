package com.abhijeetydv.silobackend.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Validates passwords against Silo's complexity and length requirements.
 */
public final class PasswordPolicy {

    private static final int MIN_LENGTH = 8;
    private static final int MAX_LENGTH = 100;

    private PasswordPolicy() {
    }

    /**
     * Validates that the given password meets length, character-class, and whitespace rules.
     *
     * @param password candidate password
     * @throws ResponseStatusException with 400 Bad Request if validation fails
     */
    public static void validate(String password) {
        if (password == null || password.length() < MIN_LENGTH || password.length() > MAX_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password must be between " + MIN_LENGTH + " and " + MAX_LENGTH + " characters"
            );
        }

        boolean hasUpper = false;
        boolean hasLower = false;
        boolean hasDigit = false;
        boolean hasSpecial = false;

        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (Character.isWhitespace(c)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Password must not contain whitespace"
                );
            } else if (Character.isUpperCase(c)) {
                hasUpper = true;
            } else if (Character.isLowerCase(c)) {
                hasLower = true;
            } else if (Character.isDigit(c)) {
                hasDigit = true;
            } else {
                hasSpecial = true;
            }
        }

        if (!hasUpper) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password must contain at least one uppercase letter"
            );
        }
        if (!hasLower) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password must contain at least one lowercase letter"
            );
        }
        if (!hasDigit) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password must contain at least one digit"
            );
        }
        if (!hasSpecial) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password must contain at least one special character"
            );
        }
    }
}
