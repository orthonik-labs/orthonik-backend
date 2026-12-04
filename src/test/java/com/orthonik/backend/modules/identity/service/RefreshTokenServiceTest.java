package com.orthonik.backend.modules.identity.service;

import com.orthonik.backend.modules.identity.entity.RefreshToken;
import com.orthonik.backend.modules.identity.entity.RefreshTokenStatus;
import com.orthonik.backend.modules.identity.exception.InvalidRefreshTokenException;
import com.orthonik.backend.modules.identity.repository.RefreshTokenRepository;
import com.orthonik.backend.modules.identity.security.RefreshTokenProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
    private static final Duration TTL = Duration.ofDays(7);
    private static final Duration SESSION_TTL = Duration.ofDays(30);

    @Mock
    private RefreshTokenRepository repository;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final UUID userId = UUID.randomUUID();
    private final UUID familyId = UUID.randomUUID();

    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        service = serviceWith(TTL, SESSION_TTL);
    }

    // ---- startSession ----

    @Test
    void startSession_storesOnlyTheHashOfARandomToken() {
        IssuedRefreshToken issued = service.startSession(userId);

        RefreshToken saved = savedToken();
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getFamilyId()).isNotNull();
        assertThat(saved.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
        assertThat(saved.getIssuedAt()).isEqualTo(NOW);
        assertThat(saved.getExpiresAt()).isEqualTo(NOW.plus(TTL));
        assertThat(saved.getSessionExpiresAt()).isEqualTo(NOW.plus(SESSION_TTL));

        // 32 random bytes as base64url without padding = 43 characters
        assertThat(issued.token()).hasSize(43);
        assertThat(saved.getTokenHash()).isEqualTo(sha256(issued.token())).hasSize(64);
        assertThat(saved.getTokenHash()).isNotEqualTo(issued.token());
        assertThat(issued.maxAge()).isEqualTo(TTL);
    }

    @Test
    void startSession_everyLoginGetsItsOwnTokenAndFamily() {
        IssuedRefreshToken first = service.startSession(userId);
        IssuedRefreshToken second = service.startSession(userId);

        assertThat(first.token()).isNotEqualTo(second.token());

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(repository, org.mockito.Mockito.times(2)).save(captor.capture());
        assertThat(captor.getAllValues().get(0).getFamilyId())
                .isNotEqualTo(captor.getAllValues().get(1).getFamilyId());
    }

    @Test
    void startSession_idleLifetimeIsCappedBySessionLifetime() {
        RefreshTokenService longIdle = serviceWith(Duration.ofDays(40), Duration.ofDays(30));

        IssuedRefreshToken issued = longIdle.startSession(userId);

        assertThat(savedToken().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(30)));
        assertThat(issued.maxAge()).isEqualTo(Duration.ofDays(30));
    }

    // ---- rotate ----

    @Test
    void rotate_validToken_marksOldAsRotatedAndIssuesNewOneInTheSameFamily() {
        RefreshToken old = token("old-raw", RefreshTokenStatus.ACTIVE, NOW.plus(Duration.ofDays(3)), NOW.plus(Duration.ofDays(25)));
        when(repository.findByTokenHashForUpdate(sha256("old-raw"))).thenReturn(Optional.of(old));

        RefreshTokenService.Rotation rotation = service.rotate("old-raw");

        assertThat(old.getStatus()).isEqualTo(RefreshTokenStatus.ROTATED);

        // the old token must be written before the new one is inserted (one ACTIVE token per family)
        InOrder inOrder = inOrder(repository);
        inOrder.verify(repository).saveAndFlush(old);
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        inOrder.verify(repository).save(captor.capture());

        RefreshToken next = captor.getValue();
        assertThat(next.getFamilyId()).isEqualTo(familyId);
        assertThat(next.getUserId()).isEqualTo(userId);
        assertThat(next.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
        assertThat(next.getIssuedAt()).isEqualTo(NOW);
        assertThat(next.getExpiresAt()).isEqualTo(NOW.plus(TTL));
        assertThat(next.getSessionExpiresAt()).isEqualTo(old.getSessionExpiresAt());
        assertThat(next.getTokenHash()).isEqualTo(sha256(rotation.refreshToken().token()));
        assertThat(rotation.refreshToken().token()).isNotEqualTo("old-raw");
        assertThat(rotation.userId()).isEqualTo(userId);
        assertThat(rotation.familyId()).isEqualTo(familyId);
    }

    @Test
    void rotate_nearTheEndOfTheSession_newTokenNeverOutlivesTheSession() {
        Instant sessionEnd = NOW.plus(Duration.ofDays(2));
        RefreshToken old = token("old-raw", RefreshTokenStatus.ACTIVE, NOW.plus(Duration.ofDays(1)), sessionEnd);
        when(repository.findByTokenHashForUpdate(sha256("old-raw"))).thenReturn(Optional.of(old));

        RefreshTokenService.Rotation rotation = service.rotate("old-raw");

        assertThat(savedToken().getExpiresAt()).isEqualTo(sessionEnd);
        assertThat(rotation.refreshToken().maxAge()).isEqualTo(Duration.ofDays(2));
    }

    @Test
    void rotate_unknownToken_isRejected() {
        when(repository.findByTokenHashForUpdate(sha256("unknown"))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.rotate("unknown"))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(repository, never()).save(any());
        verify(repository, never()).revokeFamily(any());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rotate_missingToken_isRejectedWithoutTouchingTheDatabase(String raw) {
        assertThatThrownBy(() -> service.rotate(raw))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @EnumSource(value = RefreshTokenStatus.class, names = {"ROTATED", "REVOKED"})
    void rotate_tokenThatIsNotActive_revokesTheWholeFamily(RefreshTokenStatus status) {
        RefreshToken used = token("used-raw", status, NOW.plus(Duration.ofDays(3)), NOW.plus(Duration.ofDays(25)));
        when(repository.findByTokenHashForUpdate(sha256("used-raw"))).thenReturn(Optional.of(used));

        assertThatThrownBy(() -> service.rotate("used-raw"))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(repository).revokeFamily(familyId);
        verify(repository, never()).saveAndFlush(any());
        verify(repository, never()).save(any());
    }

    @Test
    void rotate_expiredToken_isRejectedAndNothingChanges() {
        RefreshToken expired = token("expired-raw", RefreshTokenStatus.ACTIVE, NOW.minusSeconds(1), NOW.plus(Duration.ofDays(25)));
        when(repository.findByTokenHashForUpdate(sha256("expired-raw"))).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.rotate("expired-raw"))
                .isInstanceOf(InvalidRefreshTokenException.class);

        assertThat(expired.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
        verify(repository, never()).saveAndFlush(any());
        verify(repository, never()).save(any());
        verify(repository, never()).revokeFamily(any());
    }

    @Test
    void rotate_tokenExpiringExactlyNow_isRejected() {
        RefreshToken boundary = token("boundary-raw", RefreshTokenStatus.ACTIVE, NOW, NOW.plus(Duration.ofDays(25)));
        when(repository.findByTokenHashForUpdate(sha256("boundary-raw"))).thenReturn(Optional.of(boundary));

        assertThatThrownBy(() -> service.rotate("boundary-raw"))
                .isInstanceOf(InvalidRefreshTokenException.class);
    }

    // ---- revokeSession / revokeFamily ----

    @Test
    void revokeSession_knownToken_revokesItsFamily() {
        RefreshToken current = token("raw", RefreshTokenStatus.ACTIVE, NOW.plus(Duration.ofDays(3)), NOW.plus(Duration.ofDays(25)));
        when(repository.findByTokenHash(sha256("raw"))).thenReturn(Optional.of(current));

        service.revokeSession("raw");

        verify(repository).revokeFamily(familyId);
    }

    @Test
    void revokeSession_alreadyRotatedToken_stillEndsTheSession() {
        RefreshToken stale = token("stale", RefreshTokenStatus.ROTATED, NOW.plus(Duration.ofDays(3)), NOW.plus(Duration.ofDays(25)));
        when(repository.findByTokenHash(sha256("stale"))).thenReturn(Optional.of(stale));

        service.revokeSession("stale");

        verify(repository).revokeFamily(familyId);
    }

    @Test
    void revokeSession_unknownToken_isIgnored() {
        when(repository.findByTokenHash(sha256("unknown"))).thenReturn(Optional.empty());

        service.revokeSession("unknown");

        verify(repository, never()).revokeFamily(any());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void revokeSession_missingToken_isIgnoredWithoutTouchingTheDatabase(String raw) {
        service.revokeSession(raw);

        verifyNoInteractions(repository);
    }

    @Test
    void revokeFamily_delegatesToTheRepository() {
        service.revokeFamily(familyId);

        verify(repository).revokeFamily(familyId);
    }

    // ---- helpers ----

    private RefreshTokenService serviceWith(Duration ttl, Duration sessionTtl) {
        RefreshTokenProperties properties =
                new RefreshTokenProperties(ttl, sessionTtl, "refresh_token", true, "Strict", "/api/v1/auth");
        return new RefreshTokenService(repository, properties, clock);
    }

    private RefreshToken savedToken() {
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(repository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        return captor.getValue();
    }

    private RefreshToken token(String raw, RefreshTokenStatus status, Instant expiresAt, Instant sessionExpiresAt) {
        return RefreshToken.builder()
                .id(1L)
                .userId(userId)
                .familyId(familyId)
                .tokenHash(sha256(raw))
                .status(status)
                .issuedAt(NOW.minus(Duration.ofDays(1)))
                .expiresAt(expiresAt)
                .sessionExpiresAt(sessionExpiresAt)
                .build();
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}