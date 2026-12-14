package com.monstertamers.monster.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.monstertamers.monster.internal.domain.Monster;
import com.monstertamers.monster.internal.domain.MonsterClass;
import com.monstertamers.monster.internal.persistence.MonsterRepository;
import com.monstertamers.monster.internal.persistence.MonsterSpeciesRepository;
import com.monstertamers.monster.internal.web.dto.response.MonsterDto;
import com.monstertamers.monster.internal.web.mapper.MonsterMapper;
import com.monstertamers.web.error.ApiException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class MonsterServiceLookupTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("32923c1a-e469-4014-b957-3e56f88a9a10");
    private static final UUID OTHER_ACCOUNT_ID = UUID.fromString("7b0f6c1e-5a56-4c0f-8a39-0b1f6f3f2a11");
    private static final UUID MONSTER_ID = UUID.fromString("44ed4dd1-6abd-4991-97cc-86bf95429a10");
    private static final UUID UNKNOWN_MONSTER_ID = UUID.fromString("99999999-9999-9999-9999-999999999999");

    @Mock
    private MonsterRepository monsterRepository;

    @Mock
    private MonsterSpeciesRepository monsterSpeciesRepository;

    @Mock
    private MonsterMapper monsterMapper;

    @Mock
    private MonsterGenerator monsterGenerator;

    @InjectMocks
    private MonsterService monsterService;

    @Test
    @DisplayName("An owned monster is returned as its DTO")
    void findById_ownedMonster_returnsDto() {
        Monster monster = new Monster();
        MonsterDto dto = dto();
        when(monsterRepository.findByIdAndAccountId(MONSTER_ID, ACCOUNT_ID)).thenReturn(Optional.of(monster));
        when(monsterMapper.toDto(monster)).thenReturn(dto);

        assertThat(monsterService.findById(MONSTER_ID, ACCOUNT_ID)).isSameAs(dto);
    }

    @Test
    @DisplayName("A monster of another account is not found")
    void findById_monsterOfAnotherAccount_notFound() {
        when(monsterRepository.findByIdAndAccountId(MONSTER_ID, OTHER_ACCOUNT_ID)).thenReturn(Optional.empty());

        ApiException exception = catchThrowableOfType(
                ApiException.class, () -> monsterService.findById(MONSTER_ID, OTHER_ACCOUNT_ID));

        assertThat(exception).isNotNull();
        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exception.getBody().getProperties()).containsEntry("code", "monster.not_found");
        verifyNoInteractions(monsterMapper);
    }

    @Test
    @DisplayName("An unknown monster and a foreign monster produce the same error, so ownership does not leak")
    void findById_unknownAndForeignMonsters_sameError() {
        when(monsterRepository.findByIdAndAccountId(UNKNOWN_MONSTER_ID, ACCOUNT_ID)).thenReturn(Optional.empty());
        when(monsterRepository.findByIdAndAccountId(MONSTER_ID, OTHER_ACCOUNT_ID)).thenReturn(Optional.empty());

        ApiException unknown = catchThrowableOfType(
                ApiException.class, () -> monsterService.findById(UNKNOWN_MONSTER_ID, ACCOUNT_ID));
        ApiException foreign = catchThrowableOfType(
                ApiException.class, () -> monsterService.findById(MONSTER_ID, OTHER_ACCOUNT_ID));

        assertThat(unknown).isNotNull();
        assertThat(foreign).isNotNull();
        assertThat(foreign.getStatusCode()).isEqualTo(unknown.getStatusCode());
        assertThat(foreign.getBody().getDetail()).isEqualTo(unknown.getBody().getDetail());
        assertThat(foreign.getBody().getProperties()).isEqualTo(unknown.getBody().getProperties());
    }

    @Test
    @DisplayName("The collection contains only the monsters of the requesting account")
    void findAll_returnsTheAccountsMonsters() {
        Monster monster = new Monster();
        MonsterDto dto = dto();
        when(monsterRepository.findAllByAccountId(ACCOUNT_ID)).thenReturn(List.of(monster));
        when(monsterMapper.toDto(monster)).thenReturn(dto);

        assertThat(monsterService.findAll(ACCOUNT_ID)).containsExactly(dto);
    }

    private MonsterDto dto() {
        return MonsterDto.builder()
                .id(MONSTER_ID)
                .name("Fierce Fox")
                .monsterClass(MonsterClass.FIGHTER)
                .talent(100)
                .upgrades(List.of())
                .build();
    }
}
