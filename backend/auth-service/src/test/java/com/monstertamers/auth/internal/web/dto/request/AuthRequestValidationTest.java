package com.monstertamers.auth.internal.web.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AuthRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @Test
    void registrationRequest_rejectsEmailLongerThan254Characters() {
        String longEmail = "a".repeat(245) + "@example.com"; // 257 chars
        RegistrationRequest request = new RegistrationRequest(longEmail, "Password123!", "Password123!");

        Set<ConstraintViolation<RegistrationRequest>> violations = validator.validate(request);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .contains("email");
    }

    @Test
    void registrationRequest_rejectsConfirmPasswordLongerThan72Characters() {
        String longPassword = "a".repeat(73);
        RegistrationRequest request = new RegistrationRequest("tamer@example.com", "Password123!", longPassword);

        Set<ConstraintViolation<RegistrationRequest>> violations = validator.validate(request);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .contains("confirmPassword");
    }

    @Test
    void loginRequest_rejectsEmailLongerThan254Characters() {
        String longEmail = "a".repeat(245) + "@example.com";
        LoginRequest request = new LoginRequest(longEmail, "Password123!");

        Set<ConstraintViolation<LoginRequest>> violations = validator.validate(request);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .contains("email");
    }

    @Test
    void loginRequest_rejectsPasswordLongerThan72Characters() {
        String longPassword = "a".repeat(73);
        LoginRequest request = new LoginRequest("tamer@example.com", longPassword);

        Set<ConstraintViolation<LoginRequest>> violations = validator.validate(request);

        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .contains("password");
    }

    @Test
    void loginRequest_acceptsValidBoundaryValues() {
        String validPassword = "a".repeat(72);
        LoginRequest request = new LoginRequest("tamer@example.com", validPassword);

        Set<ConstraintViolation<LoginRequest>> violations = validator.validate(request);

        assertThat(violations).isEmpty();
    }
}