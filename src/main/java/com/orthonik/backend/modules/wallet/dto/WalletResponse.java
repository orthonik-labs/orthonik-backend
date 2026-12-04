package com.orthonik.backend.modules.wallet.dto;

import com.orthonik.backend.modules.wallet.entity.WalletStatus;

import java.time.Instant;
import java.util.UUID;

public record WalletResponse(
        UUID id,
        String currency,
        String balance,
        WalletStatus status,
        Instant createdAt,
        Instant updatedAt
) {
}
