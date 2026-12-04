package com.orthonik.backend.modules.identity.controller;

import com.orthonik.backend.common.response.ApiError;
import com.orthonik.backend.modules.identity.exception.InvalidRefreshTokenException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

/**
 * Same error body as the global handler, plus one extra step: a failed refresh also clears the
 * dead cookie, so the browser stops sending it. Runs before the global handler, for AuthController only.
 */
@RestControllerAdvice(assignableTypes = AuthController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class AuthExceptionHandler {

    private final RefreshCookieFactory refreshCookies;

    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<ApiError> handleInvalidRefreshToken(InvalidRefreshTokenException ex,
                                                              HttpServletRequest request) {
        ApiError body = new ApiError(Instant.now(), ex.getStatus().value(), ex.getCode(),
                ex.getMessage(), request.getRequestURI(), null);
        return ResponseEntity.status(ex.getStatus())
                .header(HttpHeaders.SET_COOKIE, refreshCookies.clear().toString())
                .body(body);
    }
}