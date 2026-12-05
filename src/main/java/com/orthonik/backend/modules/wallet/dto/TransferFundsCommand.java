package com.orthonik.backend.modules.wallet.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record TransferFundsCommand(UUID userId, UUID sourceWalletId, UUID destinationWalletId, BigDecimal amount) {
}