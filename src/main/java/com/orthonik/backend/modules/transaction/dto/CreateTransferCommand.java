package com.orthonik.backend.modules.transaction.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record CreateTransferCommand(UUID userId, UUID sourceWalletId, UUID destinationWalletId,
                                    BigDecimal amount, String idempotencyKey) {
}