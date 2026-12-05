package com.orthonik.backend.modules.wallet.dto;

import java.util.UUID;

public record TransferMovement(UUID recipientUserId, FundsMovement movement) {
}