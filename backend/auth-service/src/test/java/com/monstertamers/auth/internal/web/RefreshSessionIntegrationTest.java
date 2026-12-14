package com.monstertamers.auth.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.monstertamers.auth.internal.application.LoginAttemptLimiter;
import com.monstertamers.auth.internal.domain.Account;
import com.monstertamers.auth.internal.persistence.AccountRepository;
import com.monstertamers.auth.internal.persistence.RefreshTokenRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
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
class RefreshSessionIntegrationTest {

    private static final String EMAIL = "tamer@example.com";
    private static final String PASSWORD = "Password123!";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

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
        account.setPassword(passwordEncoder.encode(PASSWORD));
        accountRepository.saveAndFlush(account);
    }

    @Test
    void login_setsSecureHttpOnlyCookieAndNeverReturnsRefreshTokenInJson() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "email": "%s", "password": "%s" }
                                """.formatted(EMAIL, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();

        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .contains("refresh_token=")
                .contains("HttpOnly")
                .contains("Secure")
                .contains("SameSite=Strict")
                .contains("Path=/api/auth");
    }

    @Test
    void refresh_rotatesTokenAndReplayRevokesAllAccountTokens() throws Exception {
        // 1. Login to get first refresh cookie
        String firstCookieHeader = loginAndGetSetCookie();
        String firstToken = extractCookieValue(firstCookieHeader);

        // 2. Refresh -> rotates to second token
        MvcResult refreshResult = mockMvc.perform(post("/api/auth/refresh")
                        .cookie(new Cookie("refresh_token", firstToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();

        String secondToken = extractCookieValue(refreshResult.getResponse().getHeader(HttpHeaders.SET_COOKIE));
        assertThat(secondToken).isNotBlank().isNotEqualTo(firstToken);

        // 3. Replay first (revoked) token -> 401 + clears cookie + revokes second token too
        MvcResult replayResult = mockMvc.perform(post("/api/auth/refresh")
                        .cookie(new Cookie("refresh_token", firstToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.refresh_token_invalid"))
                .andReturn();

        assertThat(replayResult.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains("Max-Age=0");

        // 4. Verify every stored token for this account is now revoked in DB
        assertThat(refreshTokenRepository.findAll())
                .hasSize(2)
                .allSatisfy(token -> assertThat(token.isRevoked()).isTrue());

        // 5. Even the newer second token can no longer refresh
        mockMvc.perform(post("/api/auth/refresh")
                        .cookie(new Cookie("refresh_token", secondToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.refresh_token_invalid"));
    }

    @Test
    void refresh_missingCookie_returns401AndClearsCookie() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.refresh_token_invalid"))
                .andReturn();

        assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains("Max-Age=0");
    }

    @Test
    void logout_revokesTokenClearsCookieAndBlocksSubsequentRefresh() throws Exception {
        String refreshToken = extractCookieValue(loginAndGetSetCookie());

        MvcResult logoutResult = mockMvc.perform(post("/api/auth/logout")
                        .cookie(new Cookie("refresh_token", refreshToken)))
                .andExpect(status().isNoContent())
                .andReturn();

        assertThat(logoutResult.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains("Max-Age=0");

        mockMvc.perform(post("/api/auth/refresh")
                        .cookie(new Cookie("refresh_token", refreshToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.refresh_token_invalid"));
    }

    @Test
    void logout_missingOrUnknownCookie_returns204AndClearsCookie() throws Exception {
        MvcResult missingResult = mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isNoContent())
                .andReturn();
        assertThat(missingResult.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains("Max-Age=0");

        MvcResult unknownResult = mockMvc.perform(post("/api/auth/logout")
                        .cookie(new Cookie("refresh_token", "does-not-exist")))
                .andExpect(status().isNoContent())
                .andReturn();
        assertThat(unknownResult.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains("Max-Age=0");
    }

        @Test
    void login_fiveFailedAttemptsBlockEvenCorrectPasswordWith429() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    { "email": "%s", "password": "WrongPassword!" }
                                    """.formatted(EMAIL)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("auth.invalid_credentials"));
        }

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "email": "%s", "password": "%s" }
                                """.formatted(EMAIL, PASSWORD)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("auth.too_many_login_attempts"));
    }

    @Test
    void login_unknownEmailIsCountedSameWayAndReturns429() throws Exception {
        String unknownEmail = "nobody@example.com";
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    { "email": "%s", "password": "WrongPassword!" }
                                    """.formatted(unknownEmail)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("auth.invalid_credentials"));
        }

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "email": "%s", "password": "WrongPassword!" }
                                """.formatted(unknownEmail)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("auth.too_many_login_attempts"));
    }

    private String loginAndGetSetCookie() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "email": "%s", "password": "%s" }
                                """.formatted(EMAIL, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        return result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
    }

    private static String extractCookieValue(String setCookieHeader) {
        assertThat(setCookieHeader).isNotNull();
        String nameValue = setCookieHeader.split(";", 2)[0];
        return nameValue.substring("refresh_token=".length());
    }
}