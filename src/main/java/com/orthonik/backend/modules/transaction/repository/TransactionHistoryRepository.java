package com.orthonik.backend.modules.transaction.repository;

import com.orthonik.backend.modules.transaction.dto.TransactionHistoryRow;
import com.orthonik.backend.modules.transaction.entity.TransactionStatus;
import com.orthonik.backend.modules.transaction.entity.TransactionType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Read-only history query. Each optional filter is added only when it is set,
 * so no null parameters are ever bound.
 */
@Repository
@RequiredArgsConstructor
public class TransactionHistoryRepository {

    private final EntityManager entityManager;

    public Page<TransactionHistoryRow> find(UUID userId, Instant fromInstant, Instant toExclusiveInstant,
                                            TransactionType type, TransactionStatus status, String currency,
                                            Pageable pageable) {
        StringBuilder where = new StringBuilder(" where p.userId = :userId");
        Map<String, Object> params = new HashMap<>();
        params.put("userId", userId);

        if (fromInstant != null) {
            where.append(" and p.createdAt >= :fromInstant");
            params.put("fromInstant", fromInstant);
        }
        if (toExclusiveInstant != null) {
            where.append(" and p.createdAt < :toInstant");
            params.put("toInstant", toExclusiveInstant);
        }
        if (type != null) {
            where.append(" and t.type = :type");
            params.put("type", type);
        }
        if (status != null) {
            where.append(" and t.status = :status");
            params.put("status", status);
        }
        if (currency != null) {
            where.append(" and t.currency = :currency");
            params.put("currency", currency);
        }

        String source = " from TransactionParticipant p join Transaction t on t.id = p.transactionId" + where;

        TypedQuery<Long> countQuery = entityManager.createQuery("select count(p.id)" + source, Long.class);
        params.forEach((name, value) -> countQuery.setParameter(name, value));
        long total = countQuery.getSingleResult();
        if (total == 0) {
            return new PageImpl<>(List.of(), pageable, 0);
        }

        TypedQuery<TransactionHistoryRow> query = entityManager.createQuery(
                "select new " + TransactionHistoryRow.class.getName()
                        + "(t.id, t.type, t.status, t.amount, t.currency, t.reference, t.description,"
                        + " t.createdAt, p.direction, p.counterpartyUserId)"
                        + source + " order by p.createdAt desc, p.id desc",
                TransactionHistoryRow.class);
        params.forEach((name, value) -> query.setParameter(name, value));
        query.setFirstResult((int) pageable.getOffset());
        query.setMaxResults(pageable.getPageSize());

        return new PageImpl<>(query.getResultList(), pageable, total);
    }
}