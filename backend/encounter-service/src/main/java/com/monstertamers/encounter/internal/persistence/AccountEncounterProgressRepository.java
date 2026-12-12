package com.monstertamers.encounter.internal.persistence;

import com.monstertamers.encounter.internal.domain.AccountEncounterProgress;
import com.monstertamers.encounter.internal.domain.AccountEncounterProgressId;
import com.monstertamers.encounter.internal.domain.EncounterStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountEncounterProgressRepository
        extends JpaRepository<AccountEncounterProgress, AccountEncounterProgressId> {

    List<AccountEncounterProgress> findAllByAccountId(UUID accountId);

    Optional<AccountEncounterProgress> findByAccountIdAndEncounterId(
            UUID accountId,
            UUID encounterId
    );

    long countByAccountIdAndStatus(UUID accountId, EncounterStatus status);

    /** Atomically marks an encounter cleared; returns 1 if newly cleared, 0 if already cleared. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            value = """
                    INSERT INTO account_encounter_progress (account_id, encounter_id, status)
                    VALUES (:accountId, :encounterId, 'cleared')
                    ON CONFLICT (account_id, encounter_id)
                    DO UPDATE SET status = 'cleared'
                    WHERE account_encounter_progress.status <> 'cleared'
                    """,
            nativeQuery = true
    )
    int markCleared(@Param("accountId") UUID accountId, @Param("encounterId") UUID encounterId);

    /** Atomically unlocks an encounter if it has no row yet or is locked; never regresses 'cleared'. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            value = """
                    INSERT INTO account_encounter_progress (account_id, encounter_id, status)
                    VALUES (:accountId, :encounterId, 'available')
                    ON CONFLICT (account_id, encounter_id)
                    DO UPDATE SET status = 'available'
                    WHERE account_encounter_progress.status = 'locked'
                    """,
            nativeQuery = true
    )
    int unlockIfLocked(@Param("accountId") UUID accountId, @Param("encounterId") UUID encounterId);
}