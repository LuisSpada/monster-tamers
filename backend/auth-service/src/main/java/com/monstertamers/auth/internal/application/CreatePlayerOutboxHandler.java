package com.monstertamers.auth.internal.application;

import com.monstertamers.auth.internal.client.PlayerClient;
import com.monstertamers.outbox.OutboxHandler;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CreatePlayerOutboxHandler implements OutboxHandler<UUID> {

    public static final String TYPE = "CREATE_PLAYER";

    private final PlayerClient playerClient;

    @Override
    public String type() {

        return TYPE;
    }

    @Override
    public Class<UUID> payloadType() {

        return UUID.class;
    }

    @Override
    public void handle(UUID accountId) {

        playerClient.createPlayer(accountId);
    }
}
