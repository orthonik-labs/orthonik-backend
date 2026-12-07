package com.orthonik.backend.modules.transaction.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A validated statement request plus the figures needed for its header. */
public record StatementSummary(
        UUID userId,
        StatementFormat format,
        LocalDate from,
        LocalDate to,
        String currency,
        Instant fromInstant,
        Instant toExclusiveInstant,
        BigDecimal openingBalance,
        BigDecimal closingBalance,
        long rowCount
) {

    public String fileName() {
        return "statement-" + currency + "-" + from + "_" + to + "." + format.extension();
    }

    public String contentType() {
        return format.contentType();
    }
}