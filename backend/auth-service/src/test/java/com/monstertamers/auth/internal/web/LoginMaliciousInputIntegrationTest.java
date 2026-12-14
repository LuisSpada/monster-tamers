package com.monstertamers.auth.internal.web;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.monstertamers.auth.internal.application.LoginAttemptLimiter;
import com.monstertamers.auth.internal.domain.Account;
import com.monstertamers.auth.internal.persistence.AccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Sql(
        statements = {
                "DROP TABLE IF EXISTS refresh_token",
                "DROP TABLE IF EXISTS account"
        },
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD
)
@Sql(scripts = "/refresh-token-schema.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Sql(
        statements = {
                "DROP TABLE IF EXISTS refresh_token",
                "DROP TABLE IF EXISTS account"
        },
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD
)
class LoginMaliciousInputIntegrationTest {

    private static final String EMAIL = "tamer@example.com";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private LoginAttemptLimiter loginAttemptLimiter;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        loginAttemptLimiter.clear();
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        Account account = new Account();
        account.setEmail(EMAIL);
        account.setPassword(passwordEncoder.encode("Password123!"));
        accountRepository.saveAndFlush(account);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "tamer@example.com' OR '1'='1",
            "' OR 1=1 --@example.com",
            "<script>alert(1)</script>@example.com"
    })
    @DisplayName("A malicious email in the login form is rejected without a token")
    void login_maliciousEmail_rejected(String email) throws Exception {

        // when & then
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "email": "%s", "password": "Password123!" }
                                """.formatted(email)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    @DisplayName("An SQL injection in the password does not log the player in")
    void login_sqlInjectionPassword_rejected() throws Exception {

        // when & then
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "email": "%s", "password": "' OR '1'='1' --" }
                                """.formatted(EMAIL)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.invalid_credentials"))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }
}
