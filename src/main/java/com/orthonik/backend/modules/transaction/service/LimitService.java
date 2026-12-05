package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.LimitResponse;
import com.orthonik.backend.modules.transaction.dto.LimitsResponse;
import com.orthonik.backend.modules.transaction.entity.TransactionStatus;
import com.orthonik.backend.modules.transaction.entity.TransactionType;
import com.orthonik.backend.modules.transaction.exception.DailyLimitExceededException;
import com.orthonik.backend.modules.transaction.exception.PerTransactionLimitExceededException;
import com.orthonik.backend.modules.transaction.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(LimitProperties.class)
public class LimitService {

    private static final List<TransactionType> LIMITED_TYPES =
            List.of(TransactionType.TOPUP, TransactionType.WITHDRAWAL, TransactionType.TRANSFER);

    private final LimitProperties limitProperties;
    private final TransactionRepository transactionRepository;

    /**
     * Must be called after the user's wallet is locked and before the new
     * transaction is saved. The lock stops two requests passing together.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void check(UUID userId, TransactionType type, String currency, BigDecimal amount) {
        LimitProperties.Limit limit = limitProperties.currencies().get(currency);
        if (limit == null) {
            throw new IllegalStateException("No limits configured for " + currency);
        }
        if (amount.compareTo(limit.perTransaction()) > 0) {
            throw new PerTransactionLimitExceededException();
        }
        BigDecimal usedToday = usedSince(userId, type, currency, startOf(today()));
        if (usedToday.add(amount).compareTo(limit.daily()) > 0) {
            throw new DailyLimitExceededException();
        }
    }

    /** Today's usage for every currency and limited type. */
    @Transactional(readOnly = true)
    public LimitsResponse getToday(UUID userId) {
        LocalDate today = today();
        Instant since = startOf(today);

        List<LimitResponse> limits = limitProperties.currencies().entrySet().stream()
                .flatMap(entry -> LIMITED_TYPES.stream()
                        .map(type -> toResponse(userId, entry.getKey(), type, entry.getValue(), since)))
                .toList();

        return new LimitsResponse(startOf(today.plusDays(1)), limits);
    }

    private LimitResponse toResponse(UUID userId, String currency, TransactionType type,
                                     LimitProperties.Limit limit, Instant since) {
        BigDecimal used = usedSince(userId, type, currency, since);
        // Never negative, even if a limit is lowered during the day.
        BigDecimal remaining = limit.daily().subtract(used).max(BigDecimal.ZERO);
        return new LimitResponse(currency, type.name(),
                money(limit.perTransaction()), money(limit.daily()), money(used), money(remaining));
    }

    private BigDecimal usedSince(UUID userId, TransactionType type, String currency, Instant since) {
        return transactionRepository
                .sumAmountSince(userId, type, currency, TransactionStatus.COMPLETED, since)
                .orElse(BigDecimal.ZERO);
    }

    private LocalDate today() {
        return LocalDate.now(limitProperties.zone());
    }

    private Instant startOf(LocalDate date) {
        return date.atStartOfDay(limitProperties.zone()).toInstant();
    }

    private String money(BigDecimal amount) {
        return amount.setScale(4).toPlainString();
    }
}