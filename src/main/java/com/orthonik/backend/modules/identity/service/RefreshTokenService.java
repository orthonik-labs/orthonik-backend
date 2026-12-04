package com.orthonik.backend.modules.identity.service;

import com.orthonik.backend.modules.identity.entity.RefreshToken;
import com.orthonik.backend.modules.identity.entity.RefreshTokenStatus;
import com.orthonik.backend.modules.identity.exception.InvalidRefreshTokenException;
import com.orthonik.backend.modules.identity.repository.RefreshTokenRepository;
import com.orthonik.backend.modules.identity.security.RefreshTokenProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Creates, rotates and revokes refresh tokens.
 * <p>
 * A "family" is every token that comes from one login. Each refresh replaces the token with a new
 * one in the same family. If an already-used token shows up again, it was probably stolen, so the
 * whole family is revoked.
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final int TOKEN_BYTES = 32;

    private final RefreshTokenRepository repository;
    private final RefreshTokenProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public record Rotation(UUID userId, UUID familyId, IssuedRefreshToken refreshToken) {
    }

    /** Starts a new session (a new family) for a user who just logged in. */
    @Transactional
    public IssuedRefreshToken startSession(UUID userId) {
        Instant now = clock.instant();
        return issue(userId, UUID.randomUUID(), now, now.plus(properties.sessionTtl()));
    }

    /**
     * Swaps a valid refresh token for a new one in the same family.
     * <p>
     * noRollbackFor matters: when a reused token is detected we revoke the family and then throw.
     * Without it, the exception would roll back the revoke. Do not call this inside another transaction.
     */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public Rotation rotate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidRefreshTokenException();
        }
        Instant now = clock.instant();

        // the row is locked until this transaction ends
        RefreshToken current = repository.findByTokenHashForUpdate(hash(rawToken))
                .orElseThrow(InvalidRefreshTokenException::new);

        if (current.getStatus() != RefreshTokenStatus.ACTIVE) {
            // an old token came back: treat it as theft and cancel the whole session
            repository.revokeFamily(current.getFamilyId());
            throw new InvalidRefreshTokenException();
        }
        if (!current.getExpiresAt().isAfter(now)) {
            throw new InvalidRefreshTokenException();
        }

        current.setStatus(RefreshTokenStatus.ROTATED);
        // flush now: the database allows only one ACTIVE token per family, so the old one
        // must be updated before the new one is inserted
        repository.saveAndFlush(current);

        IssuedRefreshToken next = issue(current.getUserId(), current.getFamilyId(), now, current.getSessionExpiresAt());
        return new Rotation(current.getUserId(), current.getFamilyId(), next);
    }

    /** Logout: cancels the session this token belongs to. Unknown tokens are ignored. */
    @Transactional
    public void revokeSession(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        repository.findByTokenHash(hash(rawToken))
                .ifPresent(token -> repository.revokeFamily(token.getFamilyId()));
    }

    @Transactional
    public void revokeFamily(UUID familyId) {
        repository.revokeFamily(familyId);
    }

    private IssuedRefreshToken issue(UUID userId, UUID familyId, Instant now, Instant sessionExpiresAt) {
        String token = newToken();
        Instant idleExpiry = now.plus(properties.ttl());
        Instant expiresAt = idleExpiry.isBefore(sessionExpiresAt) ? idleExpiry : sessionExpiresAt;

        repository.save(RefreshToken.builder()
                .userId(userId)
                .familyId(familyId)
                .tokenHash(hash(token))
                .status(RefreshTokenStatus.ACTIVE)
                .issuedAt(now)
                .expiresAt(expiresAt)
                .sessionExpiresAt(sessionExpiresAt)
                .build());

        return new IssuedRefreshToken(token, Duration.between(now, expiresAt));
    }

    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** SHA-256 is enough here: the token is 256 bits of randomness, so it cannot be guessed or brute-forced. */
    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}