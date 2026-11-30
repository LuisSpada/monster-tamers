package com.monstertamers.encounter.internal.application;

import com.monstertamers.encounter.internal.domain.AccountEncounterProgress;
import com.monstertamers.encounter.internal.domain.BattleOutcome;
import com.monstertamers.encounter.internal.domain.EncounterStatus;
import com.monstertamers.encounter.internal.persistence.AccountEncounterProgressRepository;
import com.monstertamers.encounter.internal.persistence.BattleRepository;
import com.monstertamers.encounter.internal.persistence.EncounterRepository;
import com.monstertamers.encounter.internal.web.dto.response.ProgressSummaryDto;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AccountProgressSummaryService {

    private final EncounterRepository encounterRepository;
    private final AccountEncounterProgressRepository progressRepository;
    private final BattleRepository battleRepository;

    @Transactional(readOnly = true)
    public ProgressSummaryDto summarize(UUID accountId) {

        boolean finalBossDefeated = encounterRepository.findAllByFinalBossTrue()
                .stream()
                .anyMatch(boss -> progressRepository
                        .findByAccountIdAndEncounterId(accountId, boss.getId())
                        .map(AccountEncounterProgress::getStatus)
                        .filter(status -> status == EncounterStatus.cleared)
                        .isPresent());

        return new ProgressSummaryDto(
                (int) progressRepository.countByAccountIdAndStatus(accountId, EncounterStatus.cleared),
                (int) encounterRepository.count(),
                (int) battleRepository.countByAccountIdAndOutcome(accountId, BattleOutcome.victory),
                (int) battleRepository.countByAccountIdAndOutcome(accountId, BattleOutcome.defeat),
                finalBossDefeated
        );
    }
}
