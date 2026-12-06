package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.common.response.PageResponse;
import com.orthonik.backend.modules.transaction.dto.CounterpartyResponse;
import com.orthonik.backend.modules.transaction.dto.TransactionHistoryItemResponse;
import com.orthonik.backend.modules.transaction.dto.TransactionHistoryRow;
import com.orthonik.backend.modules.transaction.entity.TransactionStatus;
import com.orthonik.backend.modules.transaction.entity.TransactionType;
import com.orthonik.backend.modules.transaction.exception.InvalidHistoryFilterException;
import com.orthonik.backend.modules.transaction.repository.TransactionHistoryRepository;
import com.orthonik.backend.modules.user.dto.UserSummary;
import com.orthonik.backend.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TransactionHistoryService {

    // Same business zone as the daily limits.
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Dhaka");
    private static final int MAX_PAGE_SIZE = 100;

    private final TransactionHistoryRepository historyRepository;
    private final UserService userService;

    /**
     * {@code from} and {@code to} are plain dates in Asia/Dhaka, both inclusive.
     * Newest first. Any sort in the pageable is ignored.
     */
    @Transactional(readOnly = true)
    public PageResponse<TransactionHistoryItemResponse> list(UUID userId, LocalDate from, LocalDate to,
                                                             TransactionType type, TransactionStatus status,
                                                             String currency, Pageable pageable) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidHistoryFilterException("'from' must not be after 'to'");
        }
        String normalizedCurrency = normalizeCurrency(currency);

        Instant fromInstant = from == null ? null : from.atStartOfDay(BUSINESS_ZONE).toInstant();
        Instant toExclusiveInstant = to == null ? null : to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant();
        Pageable page = PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE));

        Page<TransactionHistoryRow> rows = historyRepository.find(
                userId, fromInstant, toExclusiveInstant, type, status, normalizedCurrency, page);

        Map<UUID, CounterpartyResponse> counterparties = loadCounterparties(rows);
        return PageResponse.from(rows.map(row -> toItem(row, counterparties)));
    }

    private Map<UUID, CounterpartyResponse> loadCounterparties(Page<TransactionHistoryRow> rows) {
        Set<UUID> ids = rows.getContent().stream()
                .map(TransactionHistoryRow::counterpartyUserId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        return userService.findSummariesByIds(ids).stream()
                .collect(Collectors.toMap(UserSummary::id,
                        user -> new CounterpartyResponse(user.fullName(), user.email()),
                        (first, second) -> first));
    }

    private TransactionHistoryItemResponse toItem(TransactionHistoryRow row,
                                                  Map<UUID, CounterpartyResponse> counterparties) {
        CounterpartyResponse counterparty = row.counterpartyUserId() == null
                ? null
                : counterparties.get(row.counterpartyUserId());
        return new TransactionHistoryItemResponse(
                row.id(), row.type(), row.status(), row.amount().toPlainString(), row.currency(),
                row.reference(), row.description(), row.direction(), counterparty, row.createdAt());
    }

    private String normalizeCurrency(String currency) {
        if (currency == null || currency.isBlank()) {
            return null;
        }
        String normalized = currency.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z]{3}")) {
            throw new InvalidHistoryFilterException("'currency' must be a 3-letter code");
        }
        return normalized;
    }
}