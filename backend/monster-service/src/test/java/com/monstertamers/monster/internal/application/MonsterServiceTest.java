package com.monstertamers.monster.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.monstertamers.monster.internal.domain.Monster;
import com.monstertamers.monster.internal.domain.MonsterClass;
import com.monstertamers.monster.internal.domain.MonsterSpecies;
import com.monstertamers.monster.internal.integration.dto.AddMonsterRequest;
import com.monstertamers.monster.internal.persistence.MonsterRepository;
import com.monstertamers.monster.internal.persistence.MonsterSpeciesRepository;
import com.monstertamers.monster.internal.web.dto.response.MonsterDto;
import com.monstertamers.monster.internal.web.mapper.MonsterMapper;
import com.monstertamers.web.error.ApiException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class MonsterServiceTest {

    private static final UUID ACCOUNT_ID =
            UUID.fromString("32923c1a-e469-4014-b957-3e56f88a9a10");

    private static final UUID FIRST_MONSTER_ID =
            UUID.fromString("44ed4dd1-6abd-4991-97cc-86bf95429a10");

    private static final UUID SECOND_MONSTER_ID =
            UUID.fromString("729827c5-0848-4898-bd4a-959a6d49fb92");

    private static final UUID UNKNOWN_MONSTER_ID =
            UUID.fromString("99999999-9999-9999-9999-999999999999");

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

    @Captor
    private ArgumentCaptor<List<Monster>> savedCaptor;

    @Test
    @DisplayName("initCollection skips an account that already has monsters")
    void initCollectionExistingMonstersSkipped() {
        when(monsterRepository.claimCollectionInit(ACCOUNT_ID)).thenReturn(0);

        monsterService.initCollection(ACCOUNT_ID);

        verify(monsterRepository, never()).saveAll(any());
        verifyNoInteractions(monsterSpeciesRepository);
    }

    @Test
    @DisplayName("initCollection gives an empty collection three account-owned monsters")
    void initCollectionEmptyCollectionSucceeds() {
        MonsterSpecies fox = species("Fierce Fox", MonsterClass.FIGHTER);
        when(monsterRepository.claimCollectionInit(ACCOUNT_ID)).thenReturn(1);
        when(monsterRepository.existsByAccountId(ACCOUNT_ID)).thenReturn(false);
        when(monsterSpeciesRepository.findAllByBossOnlyFalse()).thenReturn(List.of(fox));
        when(monsterGenerator.generateRandom(List.of(fox)))
                .thenAnswer(invocation -> new Monster());

        monsterService.initCollection(ACCOUNT_ID);

        verify(monsterRepository).saveAll(savedCaptor.capture());

        assertThat(savedCaptor.getValue())
                .hasSize(3)
                .allSatisfy(monster -> assertThat(monster.getAccountId()).isEqualTo(ACCOUNT_ID));
    }

    @Test
    @DisplayName("initCollection grants three distinct classes: Fighter, Guardian, and Shaman or Trickster")
    void initCollectionGrantsBalancedDistinctClasses() {
        MonsterSpecies fighter = species("Fierce Fox", MonsterClass.FIGHTER);
        MonsterSpecies guardian = species("Sturdy Cub", MonsterClass.GUARDIAN);
        MonsterSpecies shaman = species("Calm Drake", MonsterClass.SHAMAN);
        MonsterSpecies trickster = species("Sly Raccoon", MonsterClass.TRICKSTER);

        when(monsterRepository.claimCollectionInit(ACCOUNT_ID)).thenReturn(1);
        when(monsterRepository.existsByAccountId(ACCOUNT_ID)).thenReturn(false);
        when(monsterSpeciesRepository.findAllByBossOnlyFalse())
                .thenReturn(List.of(fighter, guardian, shaman, trickster));
        when(monsterGenerator.generateRandom(any())).thenAnswer(invocation -> {
            List<MonsterSpecies> pool = invocation.getArgument(0);
            Monster monster = new Monster();
            monster.setSpecies(pool.getFirst());
            return monster;
        });

        monsterService.initCollection(ACCOUNT_ID);

        verify(monsterRepository).saveAll(savedCaptor.capture());
        List<MonsterClass> classes = savedCaptor.getValue().stream()
                .map(m -> m.getSpecies().getMonsterClass())
                .toList();

        assertThat(classes).hasSize(3).doesNotHaveDuplicates();
        assertThat(classes).contains(MonsterClass.FIGHTER, MonsterClass.GUARDIAN);
        assertThat(classes).anyMatch(c -> c == MonsterClass.SHAMAN || c == MonsterClass.TRICKSTER);
    }

    @Test
    @DisplayName("addMonster excludes boss-only species for normal class eggs")
    void addMonsterNormalEggExcludesBossSpecies() {
        MonsterSpecies cub = species("Sturdy Cub", MonsterClass.GUARDIAN);
        Monster generated = new Monster();
        generated.setSpecies(cub);
        MonsterDto expected = dto(FIRST_MONSTER_ID, "Sturdy Cub");

        when(monsterSpeciesRepository.findAllByMonsterClassAndBossOnlyFalse(MonsterClass.GUARDIAN))
                .thenReturn(List.of(cub));
        when(monsterGenerator.generateRandom(List.of(cub))).thenReturn(generated);
        when(monsterMapper.toDto(generated)).thenReturn(expected);

        MonsterDto actual = monsterService.addMonster(
                ACCOUNT_ID, new AddMonsterRequest(MonsterClass.GUARDIAN, false));

        assertThat(actual).isSameAs(expected);
        verify(monsterSpeciesRepository).findAllByMonsterClassAndBossOnlyFalse(MonsterClass.GUARDIAN);
        verify(monsterSpeciesRepository, never()).findAllByMonsterClassAndBossOnlyTrue(any());
    }

    @Test
    @DisplayName("addMonster uses boss-only species pool when bossOnly is true")
    void addMonsterBossDropUsesBossSpeciesPool() {
        MonsterSpecies titan = species("Frost Titan", MonsterClass.GUARDIAN);
        Monster generated = new Monster();
        generated.setSpecies(titan);
        MonsterDto expected = dto(FIRST_MONSTER_ID, "Frost Titan");

        when(monsterSpeciesRepository.findAllByMonsterClassAndBossOnlyTrue(MonsterClass.GUARDIAN))
                .thenReturn(List.of(titan));
        when(monsterGenerator.generateRandom(List.of(titan))).thenReturn(generated);
        when(monsterMapper.toDto(generated)).thenReturn(expected);

        MonsterDto actual = monsterService.addMonster(
                ACCOUNT_ID, new AddMonsterRequest(MonsterClass.GUARDIAN, true));

        assertThat(actual).isSameAs(expected);
        verify(monsterSpeciesRepository).findAllByMonsterClassAndBossOnlyTrue(MonsterClass.GUARDIAN);
        verify(monsterSpeciesRepository, never()).findAllByMonsterClassAndBossOnlyFalse(any());
    }

    @Test
    void battleLookupPreservesRequestedOrder() {
        Monster first = monster(FIRST_MONSTER_ID, "Fierce Fox");
        Monster second = monster(SECOND_MONSTER_ID, "Stone Bear");

        MonsterDto firstDto = dto(FIRST_MONSTER_ID, "Fierce Fox");
        MonsterDto secondDto = dto(SECOND_MONSTER_ID, "Stone Bear");

        when(monsterRepository.findAllByIdInAndAccountId(
                List.of(SECOND_MONSTER_ID, FIRST_MONSTER_ID), ACCOUNT_ID))
                .thenReturn(List.of(first, second));
        when(monsterMapper.toDto(first)).thenReturn(firstDto);
        when(monsterMapper.toDto(second)).thenReturn(secondDto);

        List<MonsterDto> result = monsterService.findOwnedForBattle(
                ACCOUNT_ID, List.of(SECOND_MONSTER_ID, FIRST_MONSTER_ID));

        assertThat(result).containsExactly(secondDto, firstDto);
        verify(monsterRepository).findAllByIdInAndAccountId(
                List.of(SECOND_MONSTER_ID, FIRST_MONSTER_ID), ACCOUNT_ID);
    }

    @Test
    void battleLookupRejectsUnownedMonster() {
        Monster first = monster(FIRST_MONSTER_ID, "Fierce Fox");

        when(monsterRepository.findAllByIdInAndAccountId(
                List.of(FIRST_MONSTER_ID, UNKNOWN_MONSTER_ID), ACCOUNT_ID))
                .thenReturn(List.of(first));

        assertThatThrownBy(() -> monsterService.findOwnedForBattle(
                ACCOUNT_ID, List.of(FIRST_MONSTER_ID, UNKNOWN_MONSTER_ID)))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getStatusCode())
                        .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT));

        verifyNoInteractions(monsterMapper);
    }

    @Test
    void battleLookupRejectsDuplicateIds() {
        assertThatThrownBy(() -> monsterService.findOwnedForBattle(
                ACCOUNT_ID, List.of(FIRST_MONSTER_ID, FIRST_MONSTER_ID)))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getStatusCode())
                        .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT));

        verifyNoInteractions(monsterRepository, monsterMapper);
    }

    @Test
    void battleLookupRejectsEmptyTeam() {
        assertThatThrownBy(() -> monsterService.findOwnedForBattle(ACCOUNT_ID, List.of()))
                .isInstanceOf(ApiException.class);

        verifyNoInteractions(monsterRepository, monsterMapper);
    }

    @Test
    void battleLookupRejectsMoreThanThreeIds() {
        List<UUID> ids = List.of(
                FIRST_MONSTER_ID,
                SECOND_MONSTER_ID,
                UUID.fromString("10000000-0000-0000-0000-000000000003"),
                UUID.fromString("10000000-0000-0000-0000-000000000004"));

        assertThatThrownBy(() -> monsterService.findOwnedForBattle(ACCOUNT_ID, ids))
                .isInstanceOf(ApiException.class);

        verifyNoInteractions(monsterRepository, monsterMapper);
    }

    private MonsterSpecies species(String name) {
        return species(name, MonsterClass.FIGHTER);
    }

    private MonsterSpecies species(String name, MonsterClass monsterClass) {
        MonsterSpecies species = new MonsterSpecies();
        species.setId(UUID.randomUUID());
        species.setName(name);
        species.setMonsterClass(monsterClass);
        return species;
    }

    private Monster monster(UUID id, String name) {
        Monster monster = new Monster();
        monster.setId(id);
        monster.setAccountId(ACCOUNT_ID);
        monster.setSpecies(species(name));
        return monster;
    }

    private MonsterDto dto(UUID id, String name) {
        return MonsterDto.builder()
                .id(id)
                .name(name)
                .monsterClass(MonsterClass.FIGHTER)
                .avatarVariant(0)
                .talent(100)
                .upgrades(List.of())
                .build();
    }
}