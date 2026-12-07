package com.orthonik.backend.modules.transaction.dto;

import com.orthonik.backend.modules.transaction.entity.ParticipantDirection;
import com.orthonik.backend.modules.transaction.entity.TransactionStatus;
import com.orthonik.backend.modules.transaction.entity.TransactionType;

import java.time.Instant;
import java.util.UUID;

/**
 * One line of the user's history. {@code direction} is from the user's side.
 * {@code counterparty} is null for top-ups and withdrawals.
 */
public record TransactionHistoryItemResponse(
        UUID id,
        TransactionType type,
        TransactionStatus status,
        String amount,
        String currency,
        String reference,
        String description,
        ParticipantDirection direction,
        CounterpartyResponse counterparty,
        Instant createdAt
) {
}