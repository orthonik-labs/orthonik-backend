package com.orthonik.backend.modules.transaction.repository;

import com.orthonik.backend.modules.transaction.entity.IdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, Long> {

    Optional<IdempotencyKey> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    /** Non-blocking lock, released automatically on commit or rollback. */
    @Query(value = "select pg_try_advisory_xact_lock(hashtextextended(:scope, 0))", nativeQuery = true)
    boolean tryLock(@Param("scope") String scope);
}