package com.monstertamers.encounter.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.monstertamers.encounter.internal.domain.AccountEncounterProgress;
import com.monstertamers.encounter.internal.domain.BattleOutcome;
import com.monstertamers.encounter.internal.domain.Encounter;
import com.monstertamers.encounter.internal.domain.EncounterStatus;
import com.monstertamers.encounter.internal.persistence.AccountEncounterProgressRepository;
import com.monstertamers.encounter.internal.persistence.BattleRepository;
import com.monstertamers.encounter.internal.persistence.EncounterRepository;
import com.monstertamers.encounter.internal.web.dto.response.ProgressSummaryDto;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AccountProgressSummaryServiceTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("32923c1a-e469-4014-b957-3e56f88a9a10");
    private static final UUID BOSS_ID = UUID.fromString("00000000-0000-0000-0000-000000000005");

    @Mock
    private EncounterRepository encounterRepository;

    @Mock
    private AccountEncounterProgressRepository progressRepository;

    @Mock
    private BattleRepository battleRepository;

    @InjectMocks
    private AccountProgressSummaryService service;

    @Test
    void summarizesClearedEncountersAndBattleRecord() {
        when(progressRepository.countByAccountIdAndStatus(ACCOUNT_ID, EncounterStatus.cleared)).thenReturn(3L);
        when(encounterRepository.count()).thenReturn(5L);
        when(battleRepository.countByAccountIdAndOutcome(ACCOUNT_ID, BattleOutcome.victory)).thenReturn(7L);
        when(battleRepository.countByAccountIdAndOutcome(ACCOUNT_ID, BattleOutcome.defeat)).thenReturn(2L);
        when(encounterRepository.findAllByFinalBossTrue()).thenReturn(List.of(finalBoss()));
        when(progressRepository.findByAccountIdAndEncounterId(ACCOUNT_ID, BOSS_ID))
                .thenReturn(Optional.of(progress(EncounterStatus.available)));

        ProgressSummaryDto summary = service.summarize(ACCOUNT_ID);

        assertThat(summary).isEqualTo(new ProgressSummaryDto(3, 5, 7, 2, false));
    }

    @Test
    void reportsTheFinalBossAsDefeatedOnceItsEncounterIsCleared() {
        when(progressRepository.countByAccountIdAndStatus(ACCOUNT_ID, EncounterStatus.cleared)).thenReturn(5L);
        when(encounterRepository.count()).thenReturn(5L);
        when(battleRepository.countByAccountIdAndOutcome(ACCOUNT_ID, BattleOutcome.victory)).thenReturn(5L);
        when(battleRepository.countByAccountIdAndOutcome(ACCOUNT_ID, BattleOutcome.defeat)).thenReturn(0L);
        when(encounterRepository.findAllByFinalBossTrue()).thenReturn(List.of(finalBoss()));
        when(progressRepository.findByAccountIdAndEncounterId(ACCOUNT_ID, BOSS_ID))
                .thenReturn(Optional.of(progress(EncounterStatus.cleared)));

        assertThat(service.summarize(ACCOUNT_ID).finalBossDefeated()).isTrue();
    }

    @Test
    void newAccountHasNoProgress() {
        when(progressRepository.countByAccountIdAndStatus(ACCOUNT_ID, EncounterStatus.cleared)).thenReturn(0L);
        when(encounterRepository.count()).thenReturn(5L);
        when(battleRepository.countByAccountIdAndOutcome(ACCOUNT_ID, BattleOutcome.victory)).thenReturn(0L);
        when(battleRepository.countByAccountIdAndOutcome(ACCOUNT_ID, BattleOutcome.defeat)).thenReturn(0L);
        when(encounterRepository.findAllByFinalBossTrue()).thenReturn(List.of(finalBoss()));
        when(progressRepository.findByAccountIdAndEncounterId(ACCOUNT_ID, BOSS_ID)).thenReturn(Optional.empty());

        assertThat(service.summarize(ACCOUNT_ID)).isEqualTo(new ProgressSummaryDto(0, 5, 0, 0, false));
    }

    private Encounter finalBoss() {
        Encounter boss = new Encounter();
        boss.setId(BOSS_ID);
        boss.setFinalBoss(true);
        return boss;
    }

    private AccountEncounterProgress progress(EncounterStatus status) {
        AccountEncounterProgress progress = new AccountEncounterProgress(ACCOUNT_ID, BOSS_ID);
        progress.setStatus(status);
        return progress;
    }
}
