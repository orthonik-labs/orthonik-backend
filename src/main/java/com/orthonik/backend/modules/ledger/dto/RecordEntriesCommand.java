package com.orthonik.backend.modules.ledger.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** One amount for both sides, so the pair is always balanced. */
public record RecordEntriesCommand(
        UUID transactionId,
        BigDecimal amount,
        UUID debitWalletId,
        BigDecimal debitBalanceAfter,
        UUID creditWalletId,
        BigDecimal creditBalanceAfter
) {
}