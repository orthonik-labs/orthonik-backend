package com.orthonik.backend.modules.transaction.dto;

import java.time.Instant;
import java.util.UUID;

public record TransactionResponse(
        UUID id,
        String type,
        String status,
        String amount,
        String currency,
        String reference,
        Instant createdAt
) {
}