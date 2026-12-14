package com.monstertamers.player.internal.persistence;

import com.monstertamers.player.internal.domain.Player;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlayerRepository extends JpaRepository<Player, UUID> {

    boolean existsByNickname(String nickname);

    Optional<Player> findByAccountId(UUID accountId);

    /** Atomically inserts a player if neither account_id nor nickname conflicts (1 = inserted, 0 = conflict). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            value = """
                    INSERT INTO player (id, account_id, nickname)
                    VALUES (:id, :accountId, :nickname)
                    ON CONFLICT DO NOTHING
                    """,
            nativeQuery = true
    )
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("accountId") UUID accountId,
            @Param("nickname") String nickname
    );
}