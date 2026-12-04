package com.orthonik.backend.modules.wallet.dto;

import com.orthonik.backend.modules.wallet.entity.WalletCurrency;

import java.util.UUID;

public record CreateWalletCommand(UUID userId, WalletCurrency currency) {
}
