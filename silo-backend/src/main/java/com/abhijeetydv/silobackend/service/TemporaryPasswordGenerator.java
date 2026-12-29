package com.abhijeetydv.silobackend.service;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/**
 * Generates cryptographically random temporary passwords that satisfy {@link PasswordPolicy}.
 */
@Component
public class TemporaryPasswordGenerator {

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnpqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SPECIAL = "!@#$%^&*-_=+";
    private static final String ALL = UPPER + LOWER + DIGITS + SPECIAL;
    private static final int LENGTH = 16;

    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * Generates a 16-character temporary password containing at least one character from each
     * required character class, shuffled with {@link SecureRandom}.
     *
     * @return generated temporary password
     */
    public String generate() {
        char[] chars = new char[LENGTH];
        chars[0] = randomChar(UPPER);
        chars[1] = randomChar(LOWER);
        chars[2] = randomChar(DIGITS);
        chars[3] = randomChar(SPECIAL);

        for (int i = 4; i < LENGTH; i++) {
            chars[i] = randomChar(ALL);
        }

        // Fisher-Yates shuffle
        for (int i = chars.length - 1; i > 0; i--) {
            int j = secureRandom.nextInt(i + 1);
            char tmp = chars[i];
            chars[i] = chars[j];
            chars[j] = tmp;
        }

        String password = new String(chars);
        PasswordPolicy.validate(password);
        return password;
    }

    private char randomChar(String pool) {
        return pool.charAt(secureRandom.nextInt(pool.length()));
    }
}
