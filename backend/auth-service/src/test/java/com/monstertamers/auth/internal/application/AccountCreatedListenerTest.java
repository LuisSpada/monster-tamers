package com.monstertamers.auth.internal.application;

import static org.mockito.Mockito.verify;

import com.monstertamers.auth.api.AccountCreated;
import com.monstertamers.outbox.OutboxService;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AccountCreatedListenerTest {

    @InjectMocks
    private AccountCreatedListener listener;

    @Mock
    private OutboxService outboxService;

    @Test
    @DisplayName("onAccountCreated enqueues player creation for the account")
    void onAccountCreated_succeeds() {

        // given
        UUID accountId = UUID.randomUUID();

        // when
        listener.onAccountCreated(new AccountCreated(accountId, "player@example.com"));

        // then
        verify(outboxService).enqueue(CreatePlayerOutboxHandler.TYPE, accountId);
    }
}
