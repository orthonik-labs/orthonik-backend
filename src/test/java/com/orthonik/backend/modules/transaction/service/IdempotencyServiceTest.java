package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.TransactionResponse;
import com.orthonik.backend.modules.transaction.entity.IdempotencyKey;
import com.orthonik.backend.modules.transaction.exception.IdempotencyKeyReusedException;
import com.orthonik.backend.modules.transaction.exception.InvalidIdempotencyKeyException;
import com.orthonik.backend.modules.transaction.exception.RequestInProgressException;
import com.orthonik.backend.modules.transaction.repository.IdempotencyKeyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdempotencyServiceTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final String LOCK_SCOPE = USER_ID + ":key-1";

    @Mock
    private IdempotencyKeyRepository repository;

    private IdempotencyService service;

    @BeforeEach
    void setUp() {
        service = new IdempotencyService(repository, JsonMapper.builder().build());
    }

    @Test
    void blankKeyIsRejected() {
        assertThatThrownBy(() -> service.claim(USER_ID, "  ", "payload"))
                .isInstanceOf(InvalidIdempotencyKeyException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void tooLongKeyIsRejected() {
        assertThatThrownBy(() -> service.claim(USER_ID, "a".repeat(101), "payload"))
                .isInstanceOf(InvalidIdempotencyKeyException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void keyLockedByAnotherRequestIsInProgress() {
        when(repository.tryLock(LOCK_SCOPE)).thenReturn(false);

        assertThatThrownBy(() -> service.claim(USER_ID, "key-1", "payload"))
                .isInstanceOf(RequestInProgressException.class);
    }

    @Test
    void newKeyHasNoStoredResponse() {
        when(repository.tryLock(LOCK_SCOPE)).thenReturn(true);
        when(repository.findByUserIdAndIdempotencyKey(USER_ID, "key-1")).thenReturn(Optional.empty());

        assertThat(service.claim(USER_ID, "key-1", "payload")).isEmpty();
    }

    @Test
    void sameKeyAndPayloadReplaysStoredResponse() {
        TransactionResponse response = response();
        stubStoredKey("payload", response);

        assertThat(service.claim(USER_ID, "key-1", "payload")).contains(response);
    }

    @Test
    void sameKeyWithDifferentPayloadIsRejected() {
        stubStoredKey("payload", response());

        assertThatThrownBy(() -> service.claim(USER_ID, "key-1", "other payload"))
                .isInstanceOf(IdempotencyKeyReusedException.class);
    }

    /** Stores through the service, then returns that row for the next lookup. */
    private void stubStoredKey(String payload, TransactionResponse response) {
        service.store(USER_ID, "key-1", payload, response);
        ArgumentCaptor<IdempotencyKey> saved = ArgumentCaptor.forClass(IdempotencyKey.class);
        verify(repository).save(saved.capture());

        when(repository.tryLock(LOCK_SCOPE)).thenReturn(true);
        when(repository.findByUserIdAndIdempotencyKey(USER_ID, "key-1"))
                .thenReturn(Optional.of(saved.getValue()));
    }

    private TransactionResponse response() {
        return new TransactionResponse(UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "TOPUP", "COMPLETED", "100.0000", "BDT", "TXN-1",
                Instant.parse("2026-12-05T10:00:00Z"));
    }
}