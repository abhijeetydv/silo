package com.abhijeetydv.silobackend.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ChatRequestValidationTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidatorFactory() {
        if (validatorFactory != null) {
            validatorFactory.close();
        }
    }

    @Test
    void questionAtMaxLengthIsValid() {
        String maxQuestion = "a".repeat(2000);
        ChatRequest request = new ChatRequest(maxQuestion);

        Set<ConstraintViolation<ChatRequest>> violations = validator.validate(request);

        assertThat(violations).isEmpty();
    }

    @Test
    void questionExceedingMaxLengthFailsValidation() {
        String tooLongQuestion = "a".repeat(2001);
        ChatRequest request = new ChatRequest(tooLongQuestion);

        Set<ConstraintViolation<ChatRequest>> violations = validator.validate(request);

        assertThat(violations)
                .extracting(ConstraintViolation::getMessage)
                .contains("Question must be at most 2000 characters");
    }

    @Test
    void blankQuestionFailsValidation() {
        ChatRequest request = new ChatRequest("   ");

        Set<ConstraintViolation<ChatRequest>> violations = validator.validate(request);

        assertThat(violations).isNotEmpty();
    }
}
