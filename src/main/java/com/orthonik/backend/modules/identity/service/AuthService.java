package com.orthonik.backend.modules.identity.service;

import com.orthonik.backend.modules.identity.dto.LoginRequest;
import com.orthonik.backend.modules.identity.dto.LoginResponse;
import com.orthonik.backend.modules.identity.dto.RegisterRequest;
import com.orthonik.backend.modules.identity.exception.InvalidCredentialsException;
import com.orthonik.backend.modules.identity.exception.InvalidRefreshTokenException;
import com.orthonik.backend.modules.identity.exception.PasswordTooLongException;
import com.orthonik.backend.modules.identity.security.JwtService;
import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import com.orthonik.backend.modules.user.dto.CreateUserCommand;
import com.orthonik.backend.modules.user.dto.UserResponse;
import com.orthonik.backend.modules.user.entity.UserStatus;
import com.orthonik.backend.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Not @Transactional on purpose: refresh-token rotation manages its own transaction, and it must
 * be able to commit a revoke even when it then throws.
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int BCRYPT_MAX_BYTES = 72;
    private static final String TOKEN_TYPE = "Bearer";

    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;

    /**
     * Registers a new user. The password is hashed here, so the user module only ever sees the hash.
     */
    public UserResponse register(RegisterRequest request) {
        // @Size counts characters, but BCrypt limits bytes: a short Bengali password can exceed 72 bytes
        if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new PasswordTooLongException();
        }

        String passwordHash = passwordEncoder.encode(request.password());
        return userService.createUser(
                new CreateUserCommand(request.email(), passwordHash, request.fullName()));
    }

    /**
     * Checks the email and password through Spring Security (which also rejects frozen and closed
     * accounts), then starts a session: a short-lived access token plus a refresh token.
     */
    public AuthResult login(LoginRequest request) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password()));
        } catch (AuthenticationException e) {
            // wrong password, unknown email, frozen or closed account: all look the same to the caller
            throw new InvalidCredentialsException();
        }

        UserDetailsImpl principal = (UserDetailsImpl) authentication.getPrincipal();
        IssuedRefreshToken refreshToken = refreshTokenService.startSession(principal.getId());
        return toResult(principal, refreshToken);
    }

    /**
     * Swaps a refresh token for a new access token and a new refresh token.
     * The user is read again, so a frozen or closed account cannot keep refreshing.
     */
    public AuthResult refresh(String rawRefreshToken) {
        RefreshTokenService.Rotation rotation = refreshTokenService.rotate(rawRefreshToken);

        UserResponse user = userService.getById(rotation.userId());
        if (user.status() != UserStatus.ACTIVE) {
            refreshTokenService.revokeFamily(rotation.familyId());
            throw new InvalidRefreshTokenException();
        }

        UserDetailsImpl principal = UserDetailsImpl.fromClaims(user.id(), user.email(), user.role().name());
        return toResult(principal, rotation.refreshToken());
    }

    /** Ends the session the refresh token belongs to. Never fails, even for unknown or missing tokens. */
    public void logout(String rawRefreshToken) {
        refreshTokenService.revokeSession(rawRefreshToken);
    }

    public UserResponse getCurrentUser(UUID userId) {
        return userService.getById(userId);
    }

    private AuthResult toResult(UserDetailsImpl principal, IssuedRefreshToken refreshToken) {
        String accessToken = jwtService.generateAccessToken(principal);
        LoginResponse response = new LoginResponse(accessToken, TOKEN_TYPE, jwtService.accessTokenTtl().toSeconds());
        return new AuthResult(response, refreshToken);
    }
}