package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.StatementFormat;
import com.orthonik.backend.modules.transaction.dto.StatementSummary;
import com.orthonik.backend.modules.transaction.exception.InvalidStatementRequestException;
import com.orthonik.backend.modules.transaction.exception.StatementTooLargeException;
import com.orthonik.backend.modules.transaction.repository.TransactionParticipantRepository;
import com.orthonik.backend.modules.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static com.orthonik.backend.modules.transaction.service.StatementTestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StatementServiceTest {

    @Mock
    private TransactionParticipantRepository participantRepository;
    @Mock
    private UserService userService;

    private StatementService service;

    @BeforeEach
    void setUp() {
        service = new StatementService(participantRepository, userService,
                List.of(new CsvStatementWriter(), new PdfStatementWriter()));
    }

    @Test
    void convertsDhakaDatesAndNormalizesInput() {
        when(participantRepository.findBalancesBefore(eq(USER_ID), eq("BDT"), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(new BigDecimal("50.0000")));

        StatementSummary summary = service.prepare(USER_ID, LocalDate.of(2025, 2, 1), LocalDate.of(2025, 2, 1),
                "bdt", "CsV");

        assertThat(summary.format()).isEqualTo(StatementFormat.CSV);
        assertThat(summary.currency()).isEqualTo("BDT");
        assertThat(summary.fromInstant()).isEqualTo(Instant.parse("2025-01-31T18:00:00Z"));
        assertThat(summary.toExclusiveInstant()).isEqualTo(Instant.parse("2025-02-01T18:00:00Z"));
        assertThat(summary.openingBalance()).isEqualByComparingTo("50");
        // No rows in the period, so closing equals opening.
        assertThat(summary.closingBalance()).isEqualByComparingTo("50");
        assertThat(summary.rowCount()).isZero();
        assertThat(summary.fileName()).isEqualTo("statement-BDT-2025-02-01_2025-02-01.csv");
    }

    @Test
    void usesLastBalanceInRangeAsClosingBalance() {
        when(participantRepository.countInRange(eq(USER_ID), eq("BDT"), any(Instant.class), any(Instant.class)))
                .thenReturn(3L);
        when(participantRepository.findLastBalancesInRange(eq(USER_ID), eq("BDT"), any(Instant.class),
                any(Instant.class), any(Pageable.class))).thenReturn(List.of(new BigDecimal("120.0000")));

        StatementSummary summary = service.prepare(USER_ID, LocalDate.of(2025, 2, 1), LocalDate.of(2025, 2, 28),
                "BDT", "csv");

        assertThat(summary.rowCount()).isEqualTo(3);
        // Nothing before the period, so opening is zero.
        assertThat(summary.openingBalance()).isEqualByComparingTo("0");
        assertThat(summary.closingBalance()).isEqualByComparingTo("120");
    }

    @Test
    void neverReadsPastNowForFuturePeriods() {
        StatementSummary summary = service.prepare(USER_ID, LocalDate.of(2999, 1, 1), LocalDate.of(2999, 1, 2),
                "BDT", "csv");

        assertThat(summary.toExclusiveInstant()).isEqualTo(summary.fromInstant());
    }

    @Test
    void acceptsA366DayPeriodAndRejectsA367DayPeriod() {
        assertThatCode(() -> service.prepare(USER_ID, LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31),
                "BDT", "csv")).doesNotThrowAnyException();

        assertThatThrownBy(() -> service.prepare(USER_ID, LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1),
                "BDT", "csv"))
                .isInstanceOf(InvalidStatementRequestException.class)
                .hasMessageContaining("366");
    }

    @Test
    void rejectsFromAfterToWithoutTouchingTheDatabase() {
        assertThatThrownBy(() -> service.prepare(USER_ID, LocalDate.of(2025, 2, 2), LocalDate.of(2025, 2, 1),
                "BDT", "csv"))
                .isInstanceOf(InvalidStatementRequestException.class)
                .hasMessageContaining("'from' must not be after 'to'");
        verifyNoInteractions(participantRepository);
    }

    @Test
    void rejectsUnknownFormat() {
        assertThatThrownBy(() -> service.prepare(USER_ID, LocalDate.of(2025, 2, 1), LocalDate.of(2025, 2, 2),
                "BDT", "xml"))
                .isInstanceOf(InvalidStatementRequestException.class)
                .hasMessageContaining("'format' must be csv or pdf");
        verifyNoInteractions(participantRepository);
    }

    @Test
    void rejectsBadCurrency() {
        assertThatThrownBy(() -> service.prepare(USER_ID, LocalDate.of(2025, 2, 1), LocalDate.of(2025, 2, 2),
                "BD", "csv")).isInstanceOf(InvalidStatementRequestException.class);
        assertThatThrownBy(() -> service.prepare(USER_ID, LocalDate.of(2025, 2, 1), LocalDate.of(2025, 2, 2),
                "B1D", "csv")).isInstanceOf(InvalidStatementRequestException.class);
        verifyNoInteractions(participantRepository);
    }

    @Test
    void capsPdfRowsButNotCsvRows() {
        when(participantRepository.countInRange(eq(USER_ID), eq("BDT"), any(Instant.class), any(Instant.class)))
                .thenReturn(5001L);
        when(participantRepository.findLastBalancesInRange(eq(USER_ID), eq("BDT"), any(Instant.class),
                any(Instant.class), any(Pageable.class))).thenReturn(List.of(new BigDecimal("1.0000")));

        assertThatThrownBy(() -> service.prepare(USER_ID, LocalDate.of(2025, 2, 1), LocalDate.of(2025, 2, 28),
                "BDT", "pdf"))
                .isInstanceOf(StatementTooLargeException.class)
                .hasFieldOrPropertyWithValue("code", "STATEMENT_TOO_LARGE")
                .hasFieldOrPropertyWithValue("status", HttpStatus.UNPROCESSABLE_CONTENT);

        assertThat(service.prepare(USER_ID, LocalDate.of(2025, 2, 1), LocalDate.of(2025, 2, 28), "BDT", "csv")
                .rowCount()).isEqualTo(5001);
    }
}