package com.orthonik.backend.modules.transaction.dto;

import com.orthonik.backend.modules.transaction.entity.ParticipantDirection;
import com.orthonik.backend.modules.transaction.entity.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Internal projection of one statement row. {@code id} is only used as a paging cursor. */
public record StatementRow(
        Long id,
        Instant createdAt,
        String reference,
        TransactionType type,
        String description,
        ParticipantDirection direction,
        BigDecimal amount,
        UUID counterpartyUserId,
        BigDecimal balanceAfter
) {
}