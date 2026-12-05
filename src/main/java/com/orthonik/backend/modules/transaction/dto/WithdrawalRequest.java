package com.orthonik.backend.modules.transaction.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

public record WithdrawalRequest(
        @NotNull UUID walletId,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal amount
) {
}