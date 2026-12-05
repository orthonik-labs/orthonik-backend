package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.LimitResponse;
import com.orthonik.backend.modules.transaction.dto.LimitsResponse;
import com.orthonik.backend.modules.transaction.entity.TransactionStatus;
import com.orthonik.backend.modules.transaction.entity.TransactionType;
import com.orthonik.backend.modules.transaction.exception.DailyLimitExceededException;
import com.orthonik.backend.modules.transaction.exception.PerTransactionLimitExceededException;
import com.orthonik.backend.modules.transaction.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LimitServiceTest {

    private static final ZoneId DHAKA = ZoneId.of("Asia/Dhaka");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    @Mock
    private TransactionRepository transactionRepository;

    private LimitService service;

    @BeforeEach
    void setUp() {
        LimitProperties properties = new LimitProperties(DHAKA, Map.of("BDT",
                new LimitProperties.Limit(new BigDecimal("25000"), new BigDecimal("50000"))));
        service = new LimitService(properties, transactionRepository);
    }

    @Test
    void amountAtBothLimitsIsAllowed() {
        stubUsed(TransactionType.TOPUP, "25000");

        assertThatCode(() -> check("25000")).doesNotThrowAnyException();
    }

    @Test
    void amountAbovePerTransactionLimitIsRejected() {
        assertThatThrownBy(() -> check("25000.0001"))
                .isInstanceOf(PerTransactionLimitExceededException.class);
        verifyNoInteractions(transactionRepository);
    }

    @Test
    void amountPassingDailyLimitIsRejected() {
        stubUsed(TransactionType.TOPUP, "49999.9999");

        assertThatThrownBy(() -> check("0.0002"))
                .isInstanceOf(DailyLimitExceededException.class);
    }

    @Test
    void usageIsCountedFromMidnightInDhaka() {
        stubUsed(TransactionType.TOPUP, "0");

        check("1");

        ArgumentCaptor<Instant> since = ArgumentCaptor.forClass(Instant.class);
        verify(transactionRepository).sumAmountSince(eq(USER_ID), eq(TransactionType.TOPUP), eq("BDT"),
                eq(TransactionStatus.COMPLETED), since.capture());
        assertThat(since.getValue().atZone(DHAKA).toLocalTime()).isEqualTo(LocalTime.MIDNIGHT);
    }

    @Test
    void summaryNeverShowsNegativeRemaining() {
        stubUsed(TransactionType.TOPUP, "60000");
        stubUsed(TransactionType.WITHDRAWAL, "10000");
        stubUsed(TransactionType.TRANSFER, "0");

        LimitsResponse response = service.getToday(USER_ID);

        assertThat(response.limits())
                .extracting(LimitResponse::type, LimitResponse::remainingToday)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("TOPUP", "0.0000"),
                        org.assertj.core.groups.Tuple.tuple("WITHDRAWAL", "40000.0000"),
                        org.assertj.core.groups.Tuple.tuple("TRANSFER", "50000.0000"));
        assertThat(response.resetsAt()).isAfter(Instant.now());
    }

    private void check(String amount) {
        service.check(USER_ID, TransactionType.TOPUP, "BDT", new BigDecimal(amount));
    }

    private void stubUsed(TransactionType type, String used) {
        when(transactionRepository.sumAmountSince(eq(USER_ID), eq(type), eq("BDT"),
                eq(TransactionStatus.COMPLETED), any(Instant.class)))
                .thenReturn(Optional.of(new BigDecimal(used)));
    }
}