package com.orthonik.backend.modules.transaction.dto;

public record LimitResponse(
        String currency,
        String type,
        String perTransaction,
        String dailyLimit,
        String usedToday,
        String remainingToday
) {
}