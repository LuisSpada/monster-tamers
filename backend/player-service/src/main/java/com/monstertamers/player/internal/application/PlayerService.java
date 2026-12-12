package com.monstertamers.player.internal.application;

import com.monstertamers.player.api.PlayerCreatedEvent;
import com.monstertamers.player.internal.domain.Player;
import com.monstertamers.player.internal.persistence.PlayerRepository;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class PlayerService {

    private static final int MAX_NICKNAME_ATTEMPTS = 20;

    private final PlayerRepository playerRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public Player createIfMissing(UUID accountId) {

        Optional<Player> existing = playerRepository.findByAccountId(accountId);
        if (existing.isPresent()) {
            log.debug("Player for account {} already exists", accountId);
            return existing.get();
        }

        for (int attempt = 0; attempt < MAX_NICKNAME_ATTEMPTS; attempt++) {
            String nickname = generateNickname(attempt);
            int inserted = playerRepository.insertIfAbsent(UUID.randomUUID(), accountId, nickname);
            if (inserted == 1) {
                Player saved = playerRepository.findByAccountId(accountId)
                        .orElseThrow(() -> new IllegalStateException("Inserted player not found for account " + accountId));
                eventPublisher.publishEvent(new PlayerCreatedEvent(saved.getAccountId()));
                log.info("Player {} created for account {}", saved.getId(), accountId);
                return saved;
            }

            Optional<Player> concurrent = playerRepository.findByAccountId(accountId);
            if (concurrent.isPresent()) {
                log.debug("Player for account {} was created concurrently", accountId);
                return concurrent.get();
            }
        }

        throw new IllegalStateException("Could not allocate a unique nickname for account " + accountId);
    }

    private String generateNickname(int attempt) {
        if (attempt < MAX_NICKNAME_ATTEMPTS - 5) {
            int number = ThreadLocalRandom.current().nextInt(1000, 10000);
            return "Tamer-" + number;
        }
        return "Tamer-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
