package com.monstertamers.encounter.internal.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.monstertamers.encounter.internal.domain.Encounter;
import com.monstertamers.encounter.internal.persistence.AccountEncounterProgressRepository;
import com.monstertamers.encounter.internal.persistence.EncounterRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EncounterProgressServiceTest {

    @InjectMocks
    private EncounterProgressService service;

    @Mock
    private EncounterRepository encounterRepository;

    @Mock
    private AccountEncounterProgressRepository progressRepository;

    private final UUID tamerId = UUID.randomUUID();

    private int lastOrder = 0;

    @Test
    @DisplayName("First victory in an encounter clears it and unlocks the next one")
    void advance_firstVictory_succeeds() {

        // given
        Encounter current = givenCurrentEncounter();
        Encounter next = encounter();
        givenNextEncounter(current, next);
        when(progressRepository.markCleared(tamerId, current.getId())).thenReturn(1);

        // when
        service.advance(tamerId, current.getId());

        // then
        verify(progressRepository).markCleared(tamerId, current.getId());
        verify(progressRepository).unlockIfLocked(tamerId, next.getId());
    }

    @Test
    @DisplayName("Replaying a cleared encounter does not unlock or modify next progress")
    void advance_replay_succeeds() {

        // given
        Encounter current = givenCurrentEncounter();
        when(progressRepository.markCleared(tamerId, current.getId())).thenReturn(0);

        // when
        service.advance(tamerId, current.getId());

        // then
        verify(progressRepository).markCleared(tamerId, current.getId());
        verify(progressRepository, never()).unlockIfLocked(any(), any());
    }

    @Test
    @DisplayName("Victory in the final encounter clears it and unlocks nothing")
    void advance_finalEncounter_succeeds() {

        // given
        Encounter current = givenCurrentEncounter();
        givenNoNextEncounter(current);
        when(progressRepository.markCleared(tamerId, current.getId())).thenReturn(1);

        // when
        service.advance(tamerId, current.getId());

        // then
        verify(progressRepository).markCleared(tamerId, current.getId());
        verify(progressRepository, never()).unlockIfLocked(any(), any());
    }

    private Encounter givenCurrentEncounter() {

        Encounter encounter = encounter();
        when(encounterRepository.findById(encounter.getId())).thenReturn(Optional.of(encounter));
        return encounter;
    }

    private void givenNextEncounter(Encounter current, Encounter next) {

        when(encounterRepository.findFirstByOrderGreaterThanOrderByOrderAsc(current.getOrder()))
                .thenReturn(Optional.of(next));
    }

    private void givenNoNextEncounter(Encounter current) {

        when(encounterRepository.findFirstByOrderGreaterThanOrderByOrderAsc(current.getOrder()))
                .thenReturn(Optional.empty());
    }

    private Encounter encounter() {

        Encounter encounter = new Encounter();
        encounter.setId(UUID.randomUUID());
        encounter.setOrder(++lastOrder);
        return encounter;
    }
}