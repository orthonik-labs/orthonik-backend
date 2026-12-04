package com.orthonik.backend.modules.wallet.dto;

import com.orthonik.backend.modules.wallet.entity.WalletCurrency;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record CreateWalletRequest(
        @NotNull
        @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter uppercase currency code")
        WalletCurrency currency
) {
}
