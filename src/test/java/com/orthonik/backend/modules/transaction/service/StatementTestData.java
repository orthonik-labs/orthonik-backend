package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.StatementFormat;
import com.orthonik.backend.modules.transaction.dto.StatementLine;
import com.orthonik.backend.modules.transaction.dto.StatementSummary;
import com.orthonik.backend.modules.transaction.entity.ParticipantDirection;
import com.orthonik.backend.modules.transaction.entity.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

final class StatementTestData {

    static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private StatementTestData() {
    }

    static StatementSummary summary(StatementFormat format, long rowCount) {
        return new StatementSummary(USER_ID, format, LocalDate.of(2025, 2, 1), LocalDate.of(2025, 2, 28), "BDT",
                Instant.parse("2025-01-31T18:00:00Z"), Instant.parse("2025-02-28T18:00:00Z"),
                new BigDecimal("1000.0000"), new BigDecimal("750.0000"), rowCount);
    }

    /** A credit transfer line with fixed date, reference, amount and balance. */
    static StatementLine line(String description, String counterpartyName, String counterpartyEmail) {
        return new StatementLine(Instant.parse("2025-01-31T18:30:00Z"), "TXN-1", TransactionType.TRANSFER,
                description, ParticipantDirection.CREDIT, new BigDecimal("100.0000"),
                new BigDecimal("1100.0000"), counterpartyName, counterpartyEmail);
    }
}