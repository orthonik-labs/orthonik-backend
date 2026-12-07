package com.orthonik.backend.modules.transaction.dto;

import com.orthonik.backend.modules.transaction.entity.ParticipantDirection;
import com.orthonik.backend.modules.transaction.entity.TransactionStatus;
import com.orthonik.backend.modules.transaction.entity.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Internal projection of one history row. Not an API contract. */
public record TransactionHistoryRow(
        UUID id,
        TransactionType type,
        TransactionStatus status,
        BigDecimal amount,
        String currency,
        String reference,
        String description,
        Instant createdAt,
        ParticipantDirection direction,
        UUID counterpartyUserId
) {
}