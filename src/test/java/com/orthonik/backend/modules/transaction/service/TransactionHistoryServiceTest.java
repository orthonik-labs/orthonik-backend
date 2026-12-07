package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.common.response.PageResponse;
import com.orthonik.backend.modules.transaction.dto.TransactionHistoryItemResponse;
import com.orthonik.backend.modules.transaction.dto.TransactionHistoryRow;
import com.orthonik.backend.modules.transaction.entity.ParticipantDirection;
import com.orthonik.backend.modules.transaction.entity.TransactionStatus;
import com.orthonik.backend.modules.transaction.entity.TransactionType;
import com.orthonik.backend.modules.transaction.exception.InvalidHistoryFilterException;
import com.orthonik.backend.modules.transaction.repository.TransactionHistoryRepository;
import com.orthonik.backend.modules.user.dto.UserSummary;
import com.orthonik.backend.modules.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionHistoryServiceTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID COUNTERPARTY_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Mock
    private TransactionHistoryRepository historyRepository;
    @Mock
    private UserService userService;

    private TransactionHistoryService service;

    @BeforeEach
    void setUp() {
        service = new TransactionHistoryService(historyRepository, userService);
    }

    private void stubEmptyPage() {
        when(historyRepository.find(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));
    }

    @Test
    void convertsDhakaDatesToUtcInstantsWithExclusiveUpperBound() {
        stubEmptyPage();

        service.list(USER_ID, LocalDate.of(2025, 2, 1), LocalDate.of(2025, 2, 1),
                null, null, null, PageRequest.of(0, 20));

        ArgumentCaptor<Instant> from = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> to = ArgumentCaptor.forClass(Instant.class);
        verify(historyRepository).find(eq(USER_ID), from.capture(), to.capture(),
                isNull(), isNull(), isNull(), any(Pageable.class));
        // Asia/Dhaka is UTC+6: 1 Feb 00:00 Dhaka = 31 Jan 18:00 UTC
        assertThat(from.getValue()).isEqualTo(Instant.parse("2025-01-31T18:00:00Z"));
        assertThat(to.getValue()).isEqualTo(Instant.parse("2025-02-01T18:00:00Z"));
    }

    @Test
    void passesNoDateBoundsWhenDatesAreMissing() {
        stubEmptyPage();

        service.list(USER_ID, null, null, null, null, null, PageRequest.of(0, 20));

        verify(historyRepository).find(eq(USER_ID), isNull(), isNull(),
                isNull(), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    void rejectsFromAfterTo() {
        assertThatThrownBy(() -> service.list(USER_ID, LocalDate.of(2025, 2, 2), LocalDate.of(2025, 2, 1),
                null, null, null, PageRequest.of(0, 20)))
                .isInstanceOf(InvalidHistoryFilterException.class)
                .hasMessageContaining("'from' must not be after 'to'");
        verifyNoInteractions(historyRepository);
    }

    @Test
    void normalizesCurrency() {
        stubEmptyPage();

        service.list(USER_ID, null, null, null, null, " bdt ", PageRequest.of(0, 20));

        verify(historyRepository).find(eq(USER_ID), isNull(), isNull(),
                isNull(), isNull(), eq("BDT"), any(Pageable.class));
    }

    @Test
    void treatsBlankCurrencyAsNoFilter() {
        stubEmptyPage();

        service.list(USER_ID, null, null, null, null, "   ", PageRequest.of(0, 20));

        verify(historyRepository).find(eq(USER_ID), isNull(), isNull(),
                isNull(), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    void rejectsCurrencyThatIsNotThreeLetters() {
        assertThatThrownBy(() -> service.list(USER_ID, null, null, null, null, "BD", PageRequest.of(0, 20)))
                .isInstanceOf(InvalidHistoryFilterException.class)
                .hasMessageContaining("currency");
        verifyNoInteractions(historyRepository);
    }

    @Test
    void capsPageSizeAndIgnoresSort() {
        stubEmptyPage();

        service.list(USER_ID, null, null, null, null, null, PageRequest.of(2, 500, Sort.by("amount")));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(historyRepository).find(eq(USER_ID), isNull(), isNull(),
                isNull(), isNull(), isNull(), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(100);
        assertThat(pageable.getValue().getSort().isUnsorted()).isTrue();
    }

    @Test
    void attachesCounterpartyToTransfersAndLeavesItNullForTopUps() {
        TransactionHistoryRow transfer = new TransactionHistoryRow(UUID.randomUUID(), TransactionType.TRANSFER,
                TransactionStatus.COMPLETED, new BigDecimal("20000.0000"), "BDT", "TXN-1", "Wallet transfer",
                Instant.parse("2025-02-01T00:00:00Z"), ParticipantDirection.CREDIT, COUNTERPARTY_ID);
        TransactionHistoryRow topUp = new TransactionHistoryRow(UUID.randomUUID(), TransactionType.TOPUP,
                TransactionStatus.COMPLETED, new BigDecimal("500.0000"), "BDT", "TXN-2", "Top-up",
                Instant.parse("2025-01-31T00:00:00Z"), ParticipantDirection.CREDIT, null);
        when(historyRepository.find(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(transfer, topUp), PageRequest.of(0, 20), 2));
        when(userService.findSummariesByIds(Set.of(COUNTERPARTY_ID)))
                .thenReturn(List.of(new UserSummary(COUNTERPARTY_ID, "Bob Karim", "bob@example.com")));

        PageResponse<TransactionHistoryItemResponse> result =
                service.list(USER_ID, null, null, null, null, null, PageRequest.of(0, 20));

        assertThat(result.content()).hasSize(2);
        TransactionHistoryItemResponse first = result.content().get(0);
        assertThat(first.amount()).isEqualTo("20000.0000");
        assertThat(first.direction()).isEqualTo(ParticipantDirection.CREDIT);
        assertThat(first.counterparty().fullName()).isEqualTo("Bob Karim");
        assertThat(first.counterparty().email()).isEqualTo("bob@example.com");
        assertThat(result.content().get(1).counterparty()).isNull();
    }
}