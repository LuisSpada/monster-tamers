package com.monstertamers.monster.internal.persistence;

import com.monstertamers.monster.internal.domain.Monster;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MonsterRepository
        extends JpaRepository<Monster, UUID> {

    List<Monster> findAllByAccountId(UUID accountId);

    Optional<Monster> findByIdAndAccountId(UUID id, UUID accountId);

    List<Monster> findAllByIdInAndAccountId(Collection<UUID> ids, UUID accountId);

    boolean existsByAccountId(UUID accountId);

    long countByAccountId(UUID accountId);

    long countByIdInAndAccountId(Collection<UUID> ids, UUID accountId);

    /** Total unspent stat points over the whole collection (0 for an empty collection). */
    @Query("select coalesce(sum(m.pendingPoints), 0L) from Monster m where m.accountId = :accountId")
    long sumPendingPointsByAccountId(@Param("accountId") UUID accountId);

    /** Row-locked variants: progression changes must not race (double spend, lost XP). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Monster> findWithLockByIdAndAccountId(UUID id, UUID accountId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Monster m where m.id in :ids and m.accountId = :accountId order by m.id asc")
    List<Monster> findAllWithLockByIdInAndAccountId(
            @Param("ids") Collection<UUID> ids,
            @Param("accountId") UUID accountId
    );

    /** Atomically claims starter-collection initialization for an account (1 = claimed, 0 = already initialized). */
    @Modifying
    @Query(
            value = "INSERT INTO account_collection_init (account_id) VALUES (:accountId) ON CONFLICT DO NOTHING",
            nativeQuery = true
    )
    int claimCollectionInit(@Param("accountId") UUID accountId);
}