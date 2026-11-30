package com.monstertamers.monster.internal.application;

import com.monstertamers.monster.internal.domain.Team;
import com.monstertamers.monster.internal.integration.dto.MonsterSummaryDto;
import com.monstertamers.monster.internal.persistence.MonsterRepository;
import com.monstertamers.monster.internal.persistence.TeamRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MonsterSummaryService {

    private final MonsterRepository monsterRepository;
    private final TeamRepository teamRepository;

    @Transactional(readOnly = true)
    public MonsterSummaryDto summarize(UUID accountId) {

        int teamSize = teamRepository.findByAccountId(accountId)
                .map(Team::getMonsterIds)
                .map(java.util.List::size)
                .orElse(0);

        return new MonsterSummaryDto(
                (int) monsterRepository.countByAccountId(accountId),
                teamSize,
                (int) monsterRepository.sumPendingPointsByAccountId(accountId)
        );
    }
}
