package com.orthonik.backend.modules.identity.service;

import com.orthonik.backend.modules.identity.dto.LoginRequest;
import com.orthonik.backend.modules.identity.dto.RegisterRequest;
import com.orthonik.backend.modules.identity.exception.InvalidCredentialsException;
import com.orthonik.backend.modules.identity.exception.InvalidRefreshTokenException;
import com.orthonik.backend.modules.identity.exception.PasswordTooLongException;
import com.orthonik.backend.modules.identity.security.JwtService;
import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import com.orthonik.backend.modules.user.dto.CreateUserCommand;
import com.orthonik.backend.modules.user.dto.UserCredentials;
import com.orthonik.backend.modules.user.dto.UserResponse;
import com.orthonik.backend.modules.user.entity.UserRole;
import com.orthonik.backend.modules.user.entity.UserStatus;
import com.orthonik.backend.modules.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserService userService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @InjectMocks
    private AuthService authService;

    // ---- register ----

    @Test
    void register_hashesPasswordAndPassesOnlyTheHashToUserModule() {
        UserResponse expected = userResponse(UUID.randomUUID(), UserRole.USER, UserStatus.ACTIVE);

        when(passwordEncoder.encode("S3cret-pass")).thenReturn("hashed-pw");
        when(userService.createUser(any(CreateUserCommand.class))).thenReturn(expected);

        UserResponse result = authService.register(
                new RegisterRequest("Ali@Example.com", "S3cret-pass", "Ali Khan"));

        ArgumentCaptor<CreateUserCommand> captor = ArgumentCaptor.forClass(CreateUserCommand.class);
        verify(userService).createUser(captor.capture());
        CreateUserCommand command = captor.getValue();

        assertThat(command.email()).isEqualTo("Ali@Example.com");
        assertThat(command.fullName()).isEqualTo("Ali Khan");
        assertThat(command.passwordHash()).isEqualTo("hashed-pw").isNotEqualTo("S3cret-pass");
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void register_passwordOf72Bytes_isAccepted() {
        when(passwordEncoder.encode("a".repeat(72))).thenReturn("hashed-pw");
        when(userService.createUser(any(CreateUserCommand.class)))
                .thenReturn(userResponse(UUID.randomUUID(), UserRole.USER, UserStatus.ACTIVE));

        UserResponse result = authService.register(
                new RegisterRequest("ali@example.com", "a".repeat(72), "Ali Khan"));

        assertThat(result.email()).isEqualTo("ali@example.com");
    }

    @Test
    void register_shortBengaliPasswordOver72Bytes_isRejected() {
        // 25 characters, but 3 bytes each in UTF-8 = 75 bytes
        String password = "\u0985".repeat(25);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("ali@example.com", password, "Ali Khan")))
                .isInstanceOf(PasswordTooLongException.class);

        verifyNoInteractions(passwordEncoder, userService);
    }

    @Test
    void registerRequest_toStringDoesNotLeakPassword() {
        RegisterRequest request = new RegisterRequest("ali@example.com", "S3cret-pass", "Ali Khan");

        assertThat(request.toString()).doesNotContain("S3cret-pass");
    }

    // ---- login ----

    @Test
    void login_validCredentials_returnsAccessTokenAndStartsARefreshSession() {
        UserDetailsImpl principal = principal();
        Authentication authenticated =
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
        IssuedRefreshToken refreshToken = new IssuedRefreshToken("refresh-value", Duration.ofDays(7));

        when(authenticationManager.authenticate(any(Authentication.class))).thenReturn(authenticated);
        when(refreshTokenService.startSession(principal.getId())).thenReturn(refreshToken);
        when(jwtService.generateAccessToken(principal)).thenReturn("jwt-value");
        when(jwtService.accessTokenTtl()).thenReturn(Duration.ofMinutes(15));

        AuthResult result = authService.login(new LoginRequest("ali@example.com", "S3cret-pass"));

        assertThat(result.response().accessToken()).isEqualTo("jwt-value");
        assertThat(result.response().tokenType()).isEqualTo("Bearer");
        assertThat(result.response().expiresIn()).isEqualTo(900);
        assertThat(result.refreshToken()).isSameAs(refreshToken);

        ArgumentCaptor<Authentication> captor = ArgumentCaptor.forClass(Authentication.class);
        verify(authenticationManager).authenticate(captor.capture());
        assertThat(captor.getValue().getPrincipal()).isEqualTo("ali@example.com");
        assertThat(captor.getValue().getCredentials()).isEqualTo("S3cret-pass");
    }

    @ParameterizedTest
    @MethodSource("authenticationFailures")
    void login_anyAuthenticationFailure_looksTheSameAndStartsNoSession(AuthenticationException failure) {
        when(authenticationManager.authenticate(any(Authentication.class))).thenThrow(failure);

        assertThatThrownBy(() -> authService.login(new LoginRequest("ali@example.com", "S3cret-pass")))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");

        verifyNoInteractions(jwtService, refreshTokenService);
    }

    static Stream<AuthenticationException> authenticationFailures() {
        return Stream.of(
                new BadCredentialsException("bad credentials"),
                new LockedException("frozen"),
                new DisabledException("closed"));
    }

    @Test
    void authResult_toStringDoesNotLeakTokens() {
        AuthResult result = new AuthResult(
                new com.orthonik.backend.modules.identity.dto.LoginResponse("jwt-value", "Bearer", 900),
                new IssuedRefreshToken("refresh-value", Duration.ofDays(7)));

        assertThat(result.toString()).doesNotContain("jwt-value").doesNotContain("refresh-value");
    }

    // ---- refresh ----

    @Test
    void refresh_validToken_returnsNewTokensForTheSameUser() {
        UUID userId = UUID.randomUUID();
        UUID familyId = UUID.randomUUID();
        IssuedRefreshToken next = new IssuedRefreshToken("next-refresh", Duration.ofDays(7));

        when(refreshTokenService.rotate("old-refresh"))
                .thenReturn(new RefreshTokenService.Rotation(userId, familyId, next));
        when(userService.getById(userId)).thenReturn(userResponse(userId, UserRole.ADMIN, UserStatus.ACTIVE));
        when(jwtService.generateAccessToken(any(UserDetailsImpl.class))).thenReturn("new-jwt");
        when(jwtService.accessTokenTtl()).thenReturn(Duration.ofMinutes(15));

        AuthResult result = authService.refresh("old-refresh");

        assertThat(result.response().accessToken()).isEqualTo("new-jwt");
        assertThat(result.response().expiresIn()).isEqualTo(900);
        assertThat(result.refreshToken()).isSameAs(next);

        ArgumentCaptor<UserDetailsImpl> captor = ArgumentCaptor.forClass(UserDetailsImpl.class);
        verify(jwtService).generateAccessToken(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo(userId);
        assertThat(captor.getValue().getUsername()).isEqualTo("ali@example.com");
        assertThat(captor.getValue().getRole()).isEqualTo("ADMIN");

        verify(refreshTokenService, never()).revokeFamily(any());
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = {"FROZEN", "CLOSED"})
    void refresh_blockedAccount_revokesTheSessionAndIsRejected(UserStatus blocked) {
        UUID userId = UUID.randomUUID();
        UUID familyId = UUID.randomUUID();

        when(refreshTokenService.rotate("old-refresh")).thenReturn(new RefreshTokenService.Rotation(
                userId, familyId, new IssuedRefreshToken("next-refresh", Duration.ofDays(7))));
        when(userService.getById(userId)).thenReturn(userResponse(userId, UserRole.USER, blocked));

        assertThatThrownBy(() -> authService.refresh("old-refresh"))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(refreshTokenService).revokeFamily(familyId);
        verifyNoInteractions(jwtService);
    }

    @Test
    void refresh_invalidToken_failsBeforeAnythingElseHappens() {
        when(refreshTokenService.rotate("bad")).thenThrow(new InvalidRefreshTokenException());

        assertThatThrownBy(() -> authService.refresh("bad"))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verifyNoInteractions(userService, jwtService);
    }

    // ---- logout ----

    @Test
    void logout_revokesTheSessionOfTheGivenToken() {
        authService.logout("some-refresh");

        verify(refreshTokenService).revokeSession("some-refresh");
    }

    @Test
    void logout_withoutToken_stillSucceeds() {
        authService.logout(null);

        verify(refreshTokenService).revokeSession(null);
    }

    // ---- current user ----

    @Test
    void getCurrentUser_returnsUserFromUserModule() {
        UUID id = UUID.randomUUID();
        UserResponse expected = userResponse(id, UserRole.USER, UserStatus.ACTIVE);
        when(userService.getById(id)).thenReturn(expected);

        assertThat(authService.getCurrentUser(id)).isEqualTo(expected);
    }

    private UserDetailsImpl principal() {
        return UserDetailsImpl.from(new UserCredentials(
                UUID.randomUUID(), "ali@example.com", "hashed-pw", UserRole.USER, UserStatus.ACTIVE));
    }

    private UserResponse userResponse(UUID id, UserRole role, UserStatus status) {
        return new UserResponse(id, "ali@example.com", "Ali Khan", role, status, Instant.now());
    }
}