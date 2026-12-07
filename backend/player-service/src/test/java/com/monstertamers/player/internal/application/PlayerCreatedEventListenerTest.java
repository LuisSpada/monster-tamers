package com.monstertamers.player.internal.application;

import static org.mockito.Mockito.verify;

import com.monstertamers.outbox.OutboxService;
import com.monstertamers.player.api.PlayerCreatedEvent;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PlayerCreatedEventListenerTest {

    @InjectMocks
    private PlayerCreatedEventListener listener;

    @Mock
    private OutboxService outboxService;

    @Test
    @DisplayName("onPlayerCreated enqueues starter collection initialization for the account")
    void onPlayerCreated_succeeds() {

        // given
        UUID accountId = UUID.randomUUID();

        // when
        listener.onPlayerCreated(new PlayerCreatedEvent(accountId));

        // then
        verify(outboxService).enqueue(InitCollectionOutboxHandler.TYPE, accountId);
    }
}
