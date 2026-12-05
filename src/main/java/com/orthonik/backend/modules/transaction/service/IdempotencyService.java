package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.TransactionResponse;
import com.orthonik.backend.modules.transaction.entity.IdempotencyKey;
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
import java.util.UUID;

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
    public Optional<TransactionResponse> claim(UUID userId, String key, String payload) {
        if (key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw new InvalidIdempotencyKeyException();
        }
        if (!idempotencyKeyRepository.tryLock(userId + ":" + key)) {
            throw new RequestInProgressException();
        }
        String requestHash = hash(payload);
        return idempotencyKeyRepository.findByUserIdAndIdempotencyKey(userId, key)
                .map(stored -> {
                    if (!stored.getRequestHash().equals(requestHash)) {
                        throw new IdempotencyKeyReusedException();
                    }
                    return jsonMapper.readValue(stored.getResponseBody(), TransactionResponse.class);
                });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void store(UUID userId, String key, String payload, TransactionResponse response) {
        idempotencyKeyRepository.save(IdempotencyKey.completed(
                userId,
                key,
                hash(payload),
                HttpStatus.CREATED.value(),
                jsonMapper.writeValueAsString(response)));
    }

    private String hash(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}