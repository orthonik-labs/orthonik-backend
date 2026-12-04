package com.orthonik.backend.modules.identity.controller;

import com.orthonik.backend.common.exception.GlobalExceptionHandler;
import com.orthonik.backend.modules.identity.dto.LoginRequest;
import com.orthonik.backend.modules.identity.dto.LoginResponse;
import com.orthonik.backend.modules.identity.dto.RegisterRequest;
import com.orthonik.backend.modules.identity.exception.InvalidCredentialsException;
import com.orthonik.backend.modules.identity.exception.InvalidRefreshTokenException;
import com.orthonik.backend.modules.identity.security.RefreshTokenProperties;
import com.orthonik.backend.modules.identity.service.AuthResult;
import com.orthonik.backend.modules.identity.service.AuthService;
import com.orthonik.backend.modules.identity.service.IssuedRefreshToken;
import com.orthonik.backend.modules.user.dto.UserResponse;
import com.orthonik.backend.modules.user.entity.UserRole;
import com.orthonik.backend.modules.user.entity.UserStatus;
import com.orthonik.backend.modules.user.exception.EmailAlreadyExistsException;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock
    private AuthService authService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        RefreshCookieFactory cookies = new RefreshCookieFactory(new RefreshTokenProperties(
                Duration.ofDays(7), Duration.ofDays(30), "refresh_token", true, "Strict", "/api/v1/auth"));

        mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(authService, cookies))
                .setControllerAdvice(new AuthExceptionHandler(cookies), new GlobalExceptionHandler())
                .build();
    }

    // ---- register ----

    @Test
    void register_validRequest_returns201WithoutAnyPasswordField() throws Exception {
        when(authService.register(any(RegisterRequest.class))).thenReturn(new UserResponse(
                UUID.randomUUID(), "ali@example.com", "Ali Khan",
                UserRole.USER, UserStatus.ACTIVE, Instant.now()));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("ali@example.com", "S3cret-pass", "Ali Khan")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("ali@example.com"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void register_invalidEmail_returns400WithEmailDetail() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("not-an-email", "S3cret-pass", "Ali Khan")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[?(@.field=='email')]").exists());

        verify(authService, never()).register(any());
    }

    @Test
    void register_shortPassword_returns400WithPasswordDetail() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("ali@example.com", "short", "Ali Khan")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[?(@.field=='password')]").exists());

        verify(authService, never()).register(any());
    }

    @Test
    void register_blankFullName_returns400WithFullNameDetail() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("ali@example.com", "S3cret-pass", "   ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[?(@.field=='fullName')]").exists());
    }

    @Test
    void register_duplicateEmail_returns409() throws Exception {
        when(authService.register(any(RegisterRequest.class))).thenThrow(new EmailAlreadyExistsException());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("ali@example.com", "S3cret-pass", "Ali Khan")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
    }

    // ---- login ----

    @Test
    void login_validRequest_returnsAccessTokenInBodyAndRefreshTokenOnlyInCookie() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenReturn(result("jwt-value", "refresh-value"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("ali@example.com", "S3cret-pass")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("jwt-value"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(refreshCookieIs("refresh-value"));
    }

    @Test
    void login_blankPassword_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("ali@example.com", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[?(@.field=='password')]").exists());

        verify(authService, never()).login(any());
    }

    @Test
    void login_invalidCredentials_returns401WithGenericMessageAndNoCookie() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenThrow(new InvalidCredentialsException());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("ali@example.com", "wrong-pass")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.message").value("Invalid email or password"))
                .andExpect(result -> assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull());
    }

    // ---- refresh ----

    @Test
    void refresh_withCookie_returnsNewAccessTokenAndRotatedCookie() throws Exception {
        when(authService.refresh("old-refresh")).thenReturn(result("new-jwt", "new-refresh"));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", "old-refresh")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new-jwt"))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(refreshCookieIs("new-refresh"));
    }

    @Test
    void refresh_withoutCookie_returns401AndClearsTheCookie() throws Exception {
        when(authService.refresh(isNull())).thenThrow(new InvalidRefreshTokenException());

        mockMvc.perform(post("/api/v1/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"))
                .andExpect(jsonPath("$.message").value("Invalid or expired refresh token"))
                .andExpect(cookieIsCleared());
    }

    @Test
    void refresh_rejectedToken_returns401AndClearsTheCookie() throws Exception {
        when(authService.refresh("stolen-refresh")).thenThrow(new InvalidRefreshTokenException());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", "stolen-refresh")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"))
                .andExpect(cookieIsCleared());
    }

    // ---- logout ----

    @Test
    void logout_withCookie_revokesTheSessionAndClearsTheCookie() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(new Cookie("refresh_token", "some-refresh")))
                .andExpect(status().isNoContent())
                .andExpect(cookieIsCleared());

        verify(authService).logout("some-refresh");
    }

    @Test
    void logout_withoutCookie_stillReturns204() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout"))
                .andExpect(status().isNoContent())
                .andExpect(cookieIsCleared());

        verify(authService).logout(isNull());
    }

    // ---- helpers ----

    private AuthResult result(String accessToken, String refreshToken) {
        return new AuthResult(
                new LoginResponse(accessToken, "Bearer", 900),
                new IssuedRefreshToken(refreshToken, Duration.ofDays(7)));
    }

    private ResultMatcher refreshCookieIs(String value) {
        return result -> assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains("refresh_token=" + value)
                .contains("HttpOnly")
                .contains("Secure")
                .contains("SameSite=Strict")
                .contains("Path=/api/v1/auth");
    }

    private ResultMatcher cookieIsCleared() {
        return result -> assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains("refresh_token=;")
                .contains("Max-Age=0")
                .contains("Path=/api/v1/auth");
    }

    private String registerBody(String email, String password, String fullName) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"fullName\":\"" + fullName + "\"}";
    }

    private String loginBody(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }
}