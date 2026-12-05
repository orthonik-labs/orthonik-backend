package com.orthonik.backend.modules.wallet.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record MoveFundsCommand(UUID walletId, UUID userId, BigDecimal amount, FundsDirection direction) {
}