package com.monstertamers.encounter.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monstertamers.encounter.TestcontainersConfiguration;
import com.monstertamers.encounter.internal.application.EncounterProgressService;
import com.monstertamers.encounter.internal.domain.AccountEncounterProgress;
import com.monstertamers.encounter.internal.domain.Encounter;
import com.monstertamers.encounter.internal.domain.EncounterStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EncounterIntegrityIntegrationTest {

    @Autowired
    private EncounterProgressService progressService;

    @Autowired
    private EncounterRepository encounterRepository;

    @Autowired
    private AccountEncounterProgressRepository progressRepository;

    @Autowired
    private JdbcClient jdbcClient;

    @Test
    @DisplayName("Concurrent first-time victories on the same encounter advance progress without PK collision")
    void concurrentAdvanceOnFirstVictorySucceedsWithoutCollision() throws Exception {
        UUID accountId = UUID.randomUUID();
        List<Encounter> encounters = encounterRepository.findAllByOrderByOrderAsc();
        UUID firstId = encounters.get(0).getId();
        UUID secondId = encounters.get(1).getId();

        runConcurrently(4, () -> {
            progressService.advance(accountId, firstId);
            return null;
        });

        assertThat(progressRepository.findByAccountIdAndEncounterId(accountId, firstId))
                .get()
                .extracting(AccountEncounterProgress::getStatus)
                .isEqualTo(EncounterStatus.cleared);
        assertThat(progressRepository.findByAccountIdAndEncounterId(accountId, secondId))
                .get()
                .extracting(AccountEncounterProgress::getStatus)
                .isEqualTo(EncounterStatus.available);
    }

    @Test
    @DisplayName("Advancing an earlier encounter never regresses an already-cleared next encounter")
    void advanceNeverRegressesAlreadyClearedNextEncounter() {
        UUID accountId = UUID.randomUUID();
        List<Encounter> encounters = encounterRepository.findAllByOrderByOrderAsc();
        UUID firstId = encounters.get(0).getId();
        UUID secondId = encounters.get(1).getId();

        AccountEncounterProgress nextAlreadyCleared = new AccountEncounterProgress(accountId, secondId);
        nextAlreadyCleared.setStatus(EncounterStatus.cleared);
        progressRepository.saveAndFlush(nextAlreadyCleared);

        progressService.advance(accountId, firstId);

        assertThat(progressRepository.findByAccountIdAndEncounterId(accountId, firstId))
                .get()
                .extracting(AccountEncounterProgress::getStatus)
                .isEqualTo(EncounterStatus.cleared);
        assertThat(progressRepository.findByAccountIdAndEncounterId(accountId, secondId))
                .get()
                .extracting(AccountEncounterProgress::getStatus)
                .isEqualTo(EncounterStatus.cleared);
    }

    @Test
    @DisplayName("Database CHECK constraints reject invalid progress statuses and zero-round battles")
    void databaseRejectsInvalidEncounterInvariants() {
        UUID accountId = UUID.randomUUID();
        UUID encounterId = encounterRepository.findAllByOrderByOrderAsc().getFirst().getId();

        assertThatThrownBy(() -> jdbcClient.sql("""
                        INSERT INTO account_encounter_progress (account_id, encounter_id, status)
                        VALUES (:accountId, :encounterId, 'invalid_status')
                        """)
                .param("accountId", accountId)
                .param("encounterId", encounterId)
                .update())
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcClient.sql("""
                        INSERT INTO battle (id, account_id, encounter_id, outcome, rounds, played_at, participants)
                        VALUES (:id, :accountId, :encounterId, 'victory', 0, now(), '[]'::jsonb)
                        """)
                .param("id", UUID.randomUUID())
                .param("accountId", accountId)
                .param("encounterId", encounterId)
                .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void runConcurrently(int threads, Callable<Void> task) throws Exception {
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Void>> futures = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                    return task.call();
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            for (Future<Void> future : futures) {
                future.get(15, TimeUnit.SECONDS);
            }
        }
    }
}