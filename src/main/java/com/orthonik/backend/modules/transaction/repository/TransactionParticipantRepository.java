package com.orthonik.backend.modules.transaction.repository;

import com.orthonik.backend.modules.transaction.dto.StatementRow;
import com.orthonik.backend.modules.transaction.entity.TransactionParticipant;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface TransactionParticipantRepository extends JpaRepository<TransactionParticipant, Long> {

    /** Balance after the user's latest line before {@code before}. Pass a page of size 1. */
    @Query("""
            select p.balanceAfter
            from TransactionParticipant p
            join Transaction t on t.id = p.transactionId
            where p.userId = :userId and t.currency = :currency and p.createdAt < :before
            order by p.createdAt desc, p.id desc
            """)
    List<BigDecimal> findBalancesBefore(@Param("userId") UUID userId, @Param("currency") String currency,
                                        @Param("before") Instant before, Pageable pageable);

    /** Balance after the user's latest line inside the range. Pass a page of size 1. */
    @Query("""
            select p.balanceAfter
            from TransactionParticipant p
            join Transaction t on t.id = p.transactionId
            where p.userId = :userId and t.currency = :currency
              and p.createdAt >= :from and p.createdAt < :to
            order by p.createdAt desc, p.id desc
            """)
    List<BigDecimal> findLastBalancesInRange(@Param("userId") UUID userId, @Param("currency") String currency,
                                             @Param("from") Instant from, @Param("to") Instant to,
                                             Pageable pageable);

    @Query("""
            select count(p.id)
            from TransactionParticipant p
            join Transaction t on t.id = p.transactionId
            where p.userId = :userId and t.currency = :currency
              and p.createdAt >= :from and p.createdAt < :to
            """)
    long countInRange(@Param("userId") UUID userId, @Param("currency") String currency,
                      @Param("from") Instant from, @Param("to") Instant to);

    /** One batch of a statement, oldest first, after the (createdAt, id) cursor. */
    @Query("""
            select new com.orthonik.backend.modules.transaction.dto.StatementRow(
                p.id, p.createdAt, t.reference, t.type, t.description,
                p.direction, t.amount, p.counterpartyUserId, p.balanceAfter)
            from TransactionParticipant p
            join Transaction t on t.id = p.transactionId
            where p.userId = :userId and t.currency = :currency
              and p.createdAt >= :from and p.createdAt < :to
              and (p.createdAt > :afterCreatedAt or (p.createdAt = :afterCreatedAt and p.id > :afterId))
            order by p.createdAt asc, p.id asc
            """)
    List<StatementRow> findStatementBatch(@Param("userId") UUID userId, @Param("currency") String currency,
                                          @Param("from") Instant from, @Param("to") Instant to,
                                          @Param("afterCreatedAt") Instant afterCreatedAt,
                                          @Param("afterId") long afterId, Pageable pageable);
}