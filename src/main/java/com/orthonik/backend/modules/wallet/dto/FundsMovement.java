package com.orthonik.backend.modules.wallet.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record FundsMovement(
        String currency,
        UUID debitWalletId,
        BigDecimal debitBalanceAfter,
        UUID creditWalletId,
        BigDecimal creditBalanceAfter
) {
}