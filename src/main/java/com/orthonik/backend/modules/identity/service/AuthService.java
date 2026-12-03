package com.orthonik.backend.modules.identity.service;

import com.orthonik.backend.modules.identity.dto.LoginRequest;
import com.orthonik.backend.modules.identity.dto.LoginResponse;
import com.orthonik.backend.modules.identity.dto.RegisterRequest;
import com.orthonik.backend.modules.identity.exception.InvalidCredentialsException;
import com.orthonik.backend.modules.identity.exception.PasswordTooLongException;
import com.orthonik.backend.modules.identity.security.JwtService;
import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import com.orthonik.backend.modules.user.dto.CreateUserCommand;
import com.orthonik.backend.modules.user.dto.UserResponse;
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

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int BCRYPT_MAX_BYTES = 72;
    private static final String TOKEN_TYPE = "Bearer";

    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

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
     * accounts) and returns a short-lived access token.
     */
    public LoginResponse login(LoginRequest request) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password()));
        } catch (AuthenticationException e) {
            // wrong password, unknown email, frozen or closed account: all look the same to the caller
            throw new InvalidCredentialsException();
        }

        UserDetailsImpl principal = (UserDetailsImpl) authentication.getPrincipal();
        String accessToken = jwtService.generateAccessToken(principal);
        return new LoginResponse(accessToken, TOKEN_TYPE, jwtService.accessTokenTtl().toSeconds());
    }

    public UserResponse getCurrentUser(UUID userId) {
        return userService.getById(userId);
    }
}