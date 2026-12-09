package com.monstertamers.auth.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.monstertamers.auth.internal.domain.Account;
import com.monstertamers.auth.internal.domain.RegistrationAttempt;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Sql(
        statements = {
                "DROP TABLE IF EXISTS refresh_token",
                "DROP TABLE IF EXISTS account",
                "DROP TABLE IF EXISTS registration_attempt"
        },
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD
)
@Sql(
        scripts = {"/refresh-token-schema.sql", "/registration-attempt-schema.sql"},
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD
)
@Sql(
        statements = {
                "DROP TABLE IF EXISTS refresh_token",
                "DROP TABLE IF EXISTS account",
                "DROP TABLE IF EXISTS registration_attempt"
        },
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD
)
class EmailEncryptionIntegrationTest {

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private RegistrationAttemptRepository registrationAttemptRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void storesEncryptedEmailInAccountTableAndSupportsLookup() {
        Account account = new Account();
        account.setEmail("secret.tamer@example.com");
        account.setPassword("$2a$10$dummybcryptpasswordhashvalue");
        Account saved = accountRepository.saveAndFlush(account);

        String rawDbEmail = jdbcTemplate.queryForObject(
                "SELECT email FROM account WHERE id = ?",
                String.class,
                saved.getId()
        );

        assertThat(rawDbEmail)
                .startsWith("v1:")
                .doesNotContain("secret.tamer")
                .doesNotContain("example.com");

        assertThat(accountRepository.existsByEmail("secret.tamer@example.com")).isTrue();
        assertThat(accountRepository.findByEmail("secret.tamer@example.com"))
                .isPresent()
                .get()
                .extracting(Account::getEmail)
                .isEqualTo("secret.tamer@example.com");
    }

    @Test
    @Transactional
    void storesEncryptedEmailInRegistrationAttemptAndSupportsDeleteByEmail() {
        RegistrationAttempt attempt = new RegistrationAttempt();
        attempt.setEmail("pending.tamer@example.com");
        attempt.setPassword("$2a$10$dummybcryptpasswordhashvalue");
        attempt.setCode("$2a$10$dummybcryptcodehashvalue");
        RegistrationAttempt saved = registrationAttemptRepository.saveAndFlush(attempt);

        String rawDbEmail = jdbcTemplate.queryForObject(
                "SELECT email FROM registration_attempt WHERE id = ?",
                String.class,
                saved.getId()
        );

        assertThat(rawDbEmail)
                .startsWith("v1:")
                .doesNotContain("pending.tamer")
                .doesNotContain("example.com");

        registrationAttemptRepository.deleteAllByEmail("pending.tamer@example.com");
        registrationAttemptRepository.flush();

        assertThat(registrationAttemptRepository.findById(saved.getId())).isEmpty();
    }
}