package com.monstertamers.auth.internal.application;

import com.monstertamers.auth.api.AccountCreated;
import com.monstertamers.outbox.OutboxService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AccountCreatedListener {

    private final OutboxService outboxService;

    @EventListener
    public void onAccountCreated(AccountCreated event) {

        outboxService.enqueue(CreatePlayerOutboxHandler.TYPE, event.accountId());
    }
}
