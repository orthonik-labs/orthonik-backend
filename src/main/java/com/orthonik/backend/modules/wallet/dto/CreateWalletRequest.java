package com.orthonik.backend.modules.wallet.dto;

import com.orthonik.backend.modules.wallet.entity.WalletCurrency;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record CreateWalletRequest(
        @NotNull
        WalletCurrency currency
) {
}
