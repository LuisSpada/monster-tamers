package com.monstertamers.monster.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.monstertamers.monster.internal.domain.Team;
import com.monstertamers.monster.internal.integration.dto.MonsterSummaryDto;
import com.monstertamers.monster.internal.persistence.MonsterRepository;
import com.monstertamers.monster.internal.persistence.TeamRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MonsterSummaryServiceTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("32923c1a-e469-4014-b957-3e56f88a9a10");

    @Mock
    private MonsterRepository monsterRepository;

    @Mock
    private TeamRepository teamRepository;

    @InjectMocks
    private MonsterSummaryService service;

    @Test
    void summarizesCollectionTeamAndPendingPoints() {
        Team team = new Team();
        team.setMonsterIds(new ArrayList<>(List.of(UUID.randomUUID(), UUID.randomUUID())));
        when(monsterRepository.countByAccountId(ACCOUNT_ID)).thenReturn(5L);
        when(monsterRepository.sumPendingPointsByAccountId(ACCOUNT_ID)).thenReturn(3L);
        when(teamRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(team));

        MonsterSummaryDto summary = service.summarize(ACCOUNT_ID);

        assertThat(summary).isEqualTo(new MonsterSummaryDto(5, 2, 3));
    }

    @Test
    void accountWithoutTeamHasTeamSizeZero() {
        when(monsterRepository.countByAccountId(ACCOUNT_ID)).thenReturn(3L);
        when(monsterRepository.sumPendingPointsByAccountId(ACCOUNT_ID)).thenReturn(0L);
        when(teamRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());

        assertThat(service.summarize(ACCOUNT_ID)).isEqualTo(new MonsterSummaryDto(3, 0, 0));
    }
}
