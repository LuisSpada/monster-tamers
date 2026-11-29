package com.monstertamers.monster.internal.persistence;

import com.monstertamers.monster.internal.domain.Monster;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface MonsterRepository
        extends JpaRepository<Monster, UUID> {

    List<Monster> findAllByAccountId(UUID accountId);

    Optional<Monster> findByIdAndAccountId(UUID id, UUID accountId);

    List<Monster> findAllByIdInAndAccountId(Collection<UUID> ids, UUID accountId);

    boolean existsByAccountId(UUID accountId);

    long countByIdInAndAccountId(Collection<UUID> ids, UUID accountId);

    /** Row-locked variants: progression changes must not race (double spend, lost XP). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Monster> findWithLockByIdAndAccountId(UUID id, UUID accountId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Monster> findAllWithLockByIdInAndAccountId(Collection<UUID> ids, UUID accountId);
}
