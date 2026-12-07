package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.StatementLine;
import com.orthonik.backend.modules.transaction.dto.StatementRow;
import com.orthonik.backend.modules.transaction.dto.StatementSummary;
import com.orthonik.backend.modules.transaction.repository.TransactionParticipantRepository;
import com.orthonik.backend.modules.user.dto.UserSummary;
import com.orthonik.backend.modules.user.service.UserService;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Reads a statement lazily in batches, so a large export never sits in memory. */
final class StatementLineIterator implements Iterator<StatementLine> {

    private final TransactionParticipantRepository participantRepository;
    private final UserService userService;
    private final StatementSummary summary;
    private final int batchSize;
    private final Map<UUID, UserSummary> userCache = new HashMap<>();

    private Instant cursorCreatedAt;
    private long cursorId = -1L;
    private Iterator<StatementLine> current = Collections.emptyIterator();
    private boolean exhausted;

    StatementLineIterator(TransactionParticipantRepository participantRepository, UserService userService,
                          StatementSummary summary, int batchSize) {
        this.participantRepository = participantRepository;
        this.userService = userService;
        this.summary = summary;
        this.batchSize = batchSize;
        this.cursorCreatedAt = summary.fromInstant();
    }

    @Override
    public boolean hasNext() {
        while (!current.hasNext() && !exhausted) {
            loadNextBatch();
        }
        return current.hasNext();
    }

    @Override
    public StatementLine next() {
        if (!hasNext()) {
            throw new NoSuchElementException();
        }
        return current.next();
    }

    private void loadNextBatch() {
        List<StatementRow> rows = participantRepository.findStatementBatch(
                summary.userId(), summary.currency(), summary.fromInstant(), summary.toExclusiveInstant(),
                cursorCreatedAt, cursorId, PageRequest.of(0, batchSize));
        if (rows.size() < batchSize) {
            exhausted = true;
        }
        if (rows.isEmpty()) {
            return;
        }

        StatementRow last = rows.get(rows.size() - 1);
        cursorCreatedAt = last.createdAt();
        cursorId = last.id();

        Set<UUID> missing = rows.stream()
                .map(StatementRow::counterpartyUserId)
                .filter(id -> id != null && !userCache.containsKey(id))
                .collect(Collectors.toSet());
        userService.findSummariesByIds(missing).forEach(user -> userCache.put(user.id(), user));

        current = rows.stream().map(this::toLine).toList().iterator();
    }

    private StatementLine toLine(StatementRow row) {
        UserSummary counterparty = row.counterpartyUserId() == null ? null : userCache.get(row.counterpartyUserId());
        return new StatementLine(row.createdAt(), row.reference(), row.type(), row.description(),
                row.direction(), row.amount(), row.balanceAfter(),
                counterparty == null ? null : counterparty.fullName(),
                counterparty == null ? null : counterparty.email());
    }
}