package com.orthonik.backend.modules.transaction.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record CreateMovementCommand(UUID userId, UUID walletId, BigDecimal amount, String idempotencyKey) {
}