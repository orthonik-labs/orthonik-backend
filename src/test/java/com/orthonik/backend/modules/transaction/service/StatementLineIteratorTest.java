package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.StatementFormat;
import com.orthonik.backend.modules.transaction.dto.StatementLine;
import com.orthonik.backend.modules.transaction.dto.StatementRow;
import com.orthonik.backend.modules.transaction.dto.StatementSummary;
import com.orthonik.backend.modules.transaction.entity.ParticipantDirection;
import com.orthonik.backend.modules.transaction.entity.TransactionType;
import com.orthonik.backend.modules.transaction.repository.TransactionParticipantRepository;
import com.orthonik.backend.modules.user.dto.UserSummary;
import com.orthonik.backend.modules.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;

import static com.orthonik.backend.modules.transaction.service.StatementTestData.USER_ID;
import static com.orthonik.backend.modules.transaction.service.StatementTestData.summary;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StatementLineIteratorTest {

    private static final UUID COUNTERPARTY_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Mock
    private TransactionParticipantRepository repository;
    @Mock
    private UserService userService;

    private StatementRow row(long id, String createdAt, UUID counterparty) {
        return new StatementRow(id, Instant.parse(createdAt), "TXN-" + id, TransactionType.TRANSFER,
                "Wallet transfer", ParticipantDirection.DEBIT, new BigDecimal("10.0000"), counterparty,
                new BigDecimal("90.0000"));
    }

    private StatementLineIterator iterator(StatementSummary summary) {
        return new StatementLineIterator(repository, userService, summary, 2);
    }

    @Test
    void readsBatchesAndAdvancesTheCursor() {
        StatementSummary summary = summary(StatementFormat.CSV, 3);
        StatementRow first = row(11, "2025-02-05T05:00:00Z", COUNTERPARTY_ID);
        StatementRow second = row(12, "2025-02-05T05:00:00Z", COUNTERPARTY_ID);
        StatementRow third = row(13, "2025-02-06T05:00:00Z", COUNTERPARTY_ID);
        when(repository.findStatementBatch(any(), any(), any(), any(), any(), anyLong(), any(Pageable.class)))
                .thenReturn(List.of(first, second), List.of(third));
        when(userService.findSummariesByIds(any()))
                .thenReturn(List.of(new UserSummary(COUNTERPARTY_ID, "Bob Karim", "bob@example.com")));

        List<StatementLine> lines = new ArrayList<>();
        iterator(summary).forEachRemaining(lines::add);

        assertThat(lines).extracting(StatementLine::reference).containsExactly("TXN-11", "TXN-12", "TXN-13");
        assertThat(lines).allSatisfy(line -> {
            assertThat(line.counterpartyName()).isEqualTo("Bob Karim");
            assertThat(line.counterpartyEmail()).isEqualTo("bob@example.com");
        });

        ArgumentCaptor<Instant> createdAt = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Long> id = ArgumentCaptor.forClass(Long.class);
        verify(repository, times(2)).findStatementBatch(eq(USER_ID), eq("BDT"), any(), any(),
                createdAt.capture(), id.capture(), any(Pageable.class));
        // First batch starts at the beginning of the period, the second after the last row seen.
        assertThat(createdAt.getAllValues()).containsExactly(summary.fromInstant(), second.createdAt());
        assertThat(id.getAllValues()).containsExactly(-1L, 12L);
        // The same counterparty is only looked up once.
        verify(userService).findSummariesByIds(Set.of(COUNTERPARTY_ID));
    }

    @Test
    void asksForAnotherBatchWhenTheLastOneWasFull() {
        when(repository.findStatementBatch(any(), any(), any(), any(), any(), anyLong(), any(Pageable.class)))
                .thenReturn(List.of(row(1, "2025-02-05T05:00:00Z", null), row(2, "2025-02-06T05:00:00Z", null)),
                        List.of());

        List<StatementLine> lines = new ArrayList<>();
        iterator(summary(StatementFormat.CSV, 2)).forEachRemaining(lines::add);

        assertThat(lines).hasSize(2);
        assertThat(lines.get(0).counterpartyName()).isNull();
        verify(repository, times(2)).findStatementBatch(any(), any(), any(), any(), any(), anyLong(),
                any(Pageable.class));
    }

    @Test
    void isEmptyWhenThereAreNoRows() {
        when(repository.findStatementBatch(any(), any(), any(), any(), any(), anyLong(), any(Pageable.class)))
                .thenReturn(List.of());

        StatementLineIterator iterator = iterator(summary(StatementFormat.CSV, 0));

        assertThat(iterator.hasNext()).isFalse();
        assertThatThrownBy(iterator::next).isInstanceOf(NoSuchElementException.class);
    }
}