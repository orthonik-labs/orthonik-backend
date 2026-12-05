package com.orthonik.backend.modules.transaction.repository;

import com.orthonik.backend.modules.transaction.entity.Transaction;
import com.orthonik.backend.modules.transaction.entity.TransactionStatus;
import com.orthonik.backend.modules.transaction.entity.TransactionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface TransactionRepository extends JpaRepository<Transaction, UUID> {

    @Query("""
            select sum(t.amount) from Transaction t
            where t.initiatedBy = :userId
              and t.type = :type
              and t.currency = :currency
              and t.status = :status
              and t.createdAt >= :since
            """)
    Optional<BigDecimal> sumAmountSince(@Param("userId") UUID userId,
                                        @Param("type") TransactionType type,
                                        @Param("currency") String currency,
                                        @Param("status") TransactionStatus status,
                                        @Param("since") Instant since);
}