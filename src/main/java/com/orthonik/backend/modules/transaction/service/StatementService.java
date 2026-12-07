package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.StatementFormat;
import com.orthonik.backend.modules.transaction.dto.StatementSummary;
import com.orthonik.backend.modules.transaction.exception.InvalidStatementRequestException;
import com.orthonik.backend.modules.transaction.exception.StatementTooLargeException;
import com.orthonik.backend.modules.transaction.repository.TransactionParticipantRepository;
import com.orthonik.backend.modules.user.dto.UserSummary;
import com.orthonik.backend.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StatementService {

    // Same business zone as the daily limits and the history filter.
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Dhaka");
    private static final long MAX_RANGE_DAYS = 366;
    private static final int PDF_MAX_ROWS = 5000;
    private static final int BATCH_SIZE = 1000;

    private final TransactionParticipantRepository participantRepository;
    private final UserService userService;
    private final List<StatementWriter> writers;

    /**
     * Validates the request and works out the header figures. Call this before writing
     * anything, so a bad request can still return a normal JSON error.
     * {@code from} and {@code to} are plain dates in Asia/Dhaka, both inclusive.
     */
    public StatementSummary prepare(UUID userId, LocalDate from, LocalDate to, String currency, String format) {
        StatementFormat statementFormat = parseFormat(format);
        if (from.isAfter(to)) {
            throw new InvalidStatementRequestException("'from' must not be after 'to'");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_RANGE_DAYS) {
            throw new InvalidStatementRequestException("The period must not be longer than " + MAX_RANGE_DAYS + " days");
        }
        String normalizedCurrency = normalizeCurrency(currency);

        Instant fromInstant = from.atStartOfDay(BUSINESS_ZONE).toInstant();
        // Never read past "now", so the header and the rows describe the same set of lines.
        Instant toExclusive = to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant();
        Instant now = Instant.now();
        if (toExclusive.isAfter(now)) {
            toExclusive = now;
        }
        if (toExclusive.isBefore(fromInstant)) {
            toExclusive = fromInstant;
        }

        long rowCount = participantRepository.countInRange(userId, normalizedCurrency, fromInstant, toExclusive);
        if (statementFormat == StatementFormat.PDF && rowCount > PDF_MAX_ROWS) {
            throw new StatementTooLargeException(PDF_MAX_ROWS);
        }

        BigDecimal opening = participantRepository
                .findBalancesBefore(userId, normalizedCurrency, fromInstant, PageRequest.of(0, 1))
                .stream().findFirst().orElse(BigDecimal.ZERO.setScale(4));
        BigDecimal closing = rowCount == 0
                ? opening
                : participantRepository
                .findLastBalancesInRange(userId, normalizedCurrency, fromInstant, toExclusive, PageRequest.of(0, 1))
                .stream().findFirst().orElse(opening);

        return new StatementSummary(userId, statementFormat, from, to, normalizedCurrency,
                fromInstant, toExclusive, opening, closing, rowCount);
    }

    /** Writes the statement to the stream. Lines are read in batches. */
    public void write(StatementSummary summary, OutputStream out) throws IOException {
        StatementWriter writer = writers.stream()
                .filter(candidate -> candidate.format() == summary.format())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No writer for " + summary.format()));

        UserSummary holder = userService.findSummariesByIds(Set.of(summary.userId())).stream()
                .findFirst()
                .orElse(new UserSummary(summary.userId(), "", ""));

        writer.write(summary, holder,
                new StatementLineIterator(participantRepository, userService, summary, BATCH_SIZE), out);
    }

    private StatementFormat parseFormat(String format) {
        try {
            return StatementFormat.valueOf(format.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new InvalidStatementRequestException("'format' must be csv or pdf");
        }
    }

    private String normalizeCurrency(String currency) {
        String normalized = currency.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z]{3}")) {
            throw new InvalidStatementRequestException("'currency' must be a 3-letter code");
        }
        return normalized;
    }
}