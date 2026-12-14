package com.monstertamers.auth.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.monstertamers.auth.internal.application.LoginAttemptLimiter;
import com.monstertamers.auth.internal.domain.Account;
import com.monstertamers.auth.internal.persistence.AccountRepository;
import com.monstertamers.contracts.audit.SecurityAuditLogger;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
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
class AuthAuditLoggingIntegrationTest {

    private static final String EMAIL = "audit-tamer@example.com";
    private static final String SECRET_PASSWORD = "Super-Secret-Password-99!";
    private static final String WRONG_PASSWORD = "Wrong-Password-Never-Log-123!";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private LoginAttemptLimiter loginAttemptLimiter;

    private MockMvc mockMvc;
    private Logger auditLogger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        loginAttemptLimiter.clear();
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        Account account = new Account();
        account.setEmail(EMAIL);
        account.setPassword(passwordEncoder.encode(SECRET_PASSWORD));
        accountRepository.saveAndFlush(account);

        auditLogger = (Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME);
        appender = new ListAppender<>();
        appender.start();
        auditLogger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        auditLogger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void successfulLoginIsAuditedWithCorrelationIdAndNeverLogsSecrets() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .header(SecurityAuditLogger.CORRELATION_ID_HEADER, "corr-login-ok")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "email": "%s", "password": "%s" }
                                """.formatted(EMAIL, SECRET_PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();

        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        String responseBody = result.getResponse().getContentAsString();

        assertThat(appender.list).hasSize(1);
        String line = appender.list.getFirst().getFormattedMessage();
        assertThat(line)
                .contains("\"event\":\"login\"")
                .contains("\"user\":\"" + EMAIL + "\"")
                .contains("\"outcome\":\"success\"")
                .contains("\"correlationId\":\"corr-login-ok\"")
                .contains("\"status\":\"200\"")
                .doesNotContain(SECRET_PASSWORD)
                .doesNotContain(responseBody)
                .doesNotContain(setCookie);
    }

    @Test
    void wrongPasswordLoginIsAuditedAsDeniedAndNeverLogsPassword() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .header(SecurityAuditLogger.CORRELATION_ID_HEADER, "corr-login-denied")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "email": "%s", "password": "%s" }
                                """.formatted(EMAIL, WRONG_PASSWORD)))
                .andExpect(status().isUnauthorized());

        assertThat(appender.list).hasSize(1);
        String line = appender.list.getFirst().getFormattedMessage();
        assertThat(line)
                .contains("\"event\":\"login\"")
                .contains("\"user\":\"" + EMAIL + "\"")
                .contains("\"outcome\":\"denied\"")
                .contains("\"correlationId\":\"corr-login-denied\"")
                .contains("\"status\":\"401\"")
                .doesNotContain(WRONG_PASSWORD);
    }

    @Test
    void invalidRefreshIsAuditedAsDeniedAndNeverLogsCookieValue() throws Exception {
        String secretCookieValue = "refresh-cookie-secret-never-log";

        mockMvc.perform(post("/api/auth/refresh")
                        .header(SecurityAuditLogger.CORRELATION_ID_HEADER, "corr-refresh-denied")
                        .cookie(new Cookie("refresh_token", secretCookieValue)))
                .andExpect(status().isUnauthorized());

        assertThat(appender.list).hasSize(1);
        String line = appender.list.getFirst().getFormattedMessage();
        assertThat(line)
                .contains("\"event\":\"refresh\"")
                .contains("\"outcome\":\"denied\"")
                .contains("\"correlationId\":\"corr-refresh-denied\"")
                .contains("\"status\":\"401\"")
                .doesNotContain(secretCookieValue);
    }

    @Test
    void logoutIsAuditedAsSuccessAndNeverLogsCookieValue() throws Exception {
        String secretCookieValue = "logout-cookie-secret-never-log";

        mockMvc.perform(post("/api/auth/logout")
                        .header(SecurityAuditLogger.CORRELATION_ID_HEADER, "corr-logout")
                        .cookie(new Cookie("refresh_token", secretCookieValue)))
                .andExpect(status().isNoContent());

        assertThat(appender.list).hasSize(1);
        String line = appender.list.getFirst().getFormattedMessage();
        assertThat(line)
                .contains("\"event\":\"logout\"")
                .contains("\"outcome\":\"success\"")
                .contains("\"correlationId\":\"corr-logout\"")
                .contains("\"status\":\"204\"")
                .doesNotContain(secretCookieValue);
    }
}