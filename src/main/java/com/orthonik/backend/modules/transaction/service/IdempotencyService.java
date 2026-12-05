package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.CreateMovementCommand;
import com.orthonik.backend.modules.transaction.dto.TransactionResponse;
import com.orthonik.backend.modules.transaction.entity.IdempotencyKey;
import com.orthonik.backend.modules.transaction.entity.TransactionType;
import com.orthonik.backend.modules.transaction.exception.IdempotencyKeyReusedException;
import com.orthonik.backend.modules.transaction.exception.InvalidIdempotencyKeyException;
import com.orthonik.backend.modules.transaction.exception.RequestInProgressException;
import com.orthonik.backend.modules.transaction.repository.IdempotencyKeyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class IdempotencyService {

    private static final int MAX_KEY_LENGTH = 100;

    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final JsonMapper jsonMapper;

    /**
     * Locks the key for this transaction. Returns the stored response if the same
     * request already succeeded, or empty if the caller must execute it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<TransactionResponse> claim(TransactionType type, CreateMovementCommand command) {
        String key = command.idempotencyKey();
        if (key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw new InvalidIdempotencyKeyException();
        }
        if (!idempotencyKeyRepository.tryLock(command.userId() + ":" + key)) {
            throw new RequestInProgressException();
        }
        String requestHash = hash(type, command);
        return idempotencyKeyRepository.findByUserIdAndIdempotencyKey(command.userId(), key)
                .map(stored -> {
                    if (!stored.getRequestHash().equals(requestHash)) {
                        throw new IdempotencyKeyReusedException();
                    }
                    return jsonMapper.readValue(stored.getResponseBody(), TransactionResponse.class);
                });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void store(TransactionType type, CreateMovementCommand command, TransactionResponse response) {
        idempotencyKeyRepository.save(IdempotencyKey.completed(
                command.userId(),
                command.idempotencyKey(),
                hash(type, command),
                HttpStatus.CREATED.value(),
                jsonMapper.writeValueAsString(response)));
    }

    // The type is part of the hash, so a top-up key cannot be reused for a withdrawal.
    // "100" and "100.00" give the same hash.
    private String hash(TransactionType type, CreateMovementCommand command) {
        String payload = type + "|" + command.walletId() + "|"
                + command.amount().stripTrailingZeros().toPlainString();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}