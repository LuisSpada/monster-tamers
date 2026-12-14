package com.monstertamers.player.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.monstertamers.player.api.PlayerCreatedEvent;
import com.monstertamers.player.internal.domain.Player;
import com.monstertamers.player.internal.persistence.PlayerRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class PlayerServiceTest {

    @Mock
    private PlayerRepository playerRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private PlayerService playerService;

    @Test
    void createIfMissing_existingAccount_returnsExistingPlayer() {
        UUID accountId = UUID.randomUUID();
        Player existing = player(accountId, "Tamer-1234");
        when(playerRepository.findByAccountId(accountId)).thenReturn(Optional.of(existing));

        Player result = playerService.createIfMissing(accountId);

        assertThat(result).isSameAs(existing);
        verify(playerRepository).findByAccountId(accountId);
        verify(playerRepository, never()).insertIfAbsent(any(), any(), anyString());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void createIfMissing_missingAccount_savesPlayerWithGeneratedNickname() {
        UUID accountId = UUID.randomUUID();
        Player saved = player(accountId, "Tamer-4321");
        when(playerRepository.findByAccountId(accountId))
            .thenReturn(Optional.empty())
            .thenReturn(Optional.of(saved));
        when(playerRepository.insertIfAbsent(any(UUID.class), eq(accountId), anyString()))
                .thenReturn(1);

        Player result = playerService.createIfMissing(accountId);

        assertThat(result).isSameAs(saved);
        verify(playerRepository).insertIfAbsent(any(UUID.class), eq(accountId), anyString());
        verify(eventPublisher).publishEvent(new PlayerCreatedEvent(accountId));
    }

    @Test
    void createIfMissing_takenNickname_generatesAnotherNickname() {
        UUID accountId = UUID.randomUUID();
        Player saved = player(accountId, "Tamer-5678");
        when(playerRepository.findByAccountId(accountId))
            .thenReturn(Optional.empty())
            .thenReturn(Optional.empty())
            .thenReturn(Optional.of(saved));
        when(playerRepository.insertIfAbsent(any(UUID.class), eq(accountId), anyString()))
                .thenReturn(0, 1);

        Player result = playerService.createIfMissing(accountId);

        assertThat(result).isSameAs(saved);
        verify(playerRepository, times(2))
                .insertIfAbsent(any(UUID.class), eq(accountId), anyString());
        verify(eventPublisher).publishEvent(new PlayerCreatedEvent(accountId));
    }

    @Test
    void createIfMissing_concurrentCreation_returnsExistingWithoutDuplicateEvent() {
        UUID accountId = UUID.randomUUID();
        Player concurrent = player(accountId, "Tamer-9999");
        when(playerRepository.findByAccountId(accountId))
            .thenReturn(Optional.empty())
            .thenReturn(Optional.of(concurrent));
        when(playerRepository.insertIfAbsent(any(UUID.class), eq(accountId), anyString()))
                .thenReturn(0);

        Player result = playerService.createIfMissing(accountId);

        assertThat(result).isSameAs(concurrent);
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    private Player player(UUID accountId, String nickname) {
        Player player = new Player();
        player.setAccountId(accountId);
        player.setNickname(nickname);
        return player;
    }
}