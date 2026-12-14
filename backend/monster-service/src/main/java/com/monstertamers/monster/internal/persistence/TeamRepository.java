package com.monstertamers.monster.internal.persistence;

import com.monstertamers.monster.internal.domain.Team;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TeamRepository extends JpaRepository<Team, UUID> {

    Optional<Team> findByAccountId(UUID accountId);

    @Modifying
    @Query(
            value = "INSERT INTO team (id, account_id) VALUES (:id, :accountId) ON CONFLICT (account_id) DO NOTHING",
            nativeQuery = true
    )
    int ensureTeamExists(@Param("id") UUID id, @Param("accountId") UUID accountId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Team> findWithLockByAccountId(UUID accountId);
}