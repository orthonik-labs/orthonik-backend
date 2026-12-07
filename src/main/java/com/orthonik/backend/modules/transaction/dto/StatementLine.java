package com.orthonik.backend.modules.transaction.dto;

import com.orthonik.backend.modules.transaction.entity.ParticipantDirection;
import com.orthonik.backend.modules.transaction.entity.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;

/** One statement line, ready to be written. Counterparty fields are null for top-ups and withdrawals. */
public record StatementLine(
        Instant createdAt,
        String reference,
        TransactionType type,
        String description,
        ParticipantDirection direction,
        BigDecimal amount,
        BigDecimal balanceAfter,
        String counterpartyName,
        String counterpartyEmail
) {
}