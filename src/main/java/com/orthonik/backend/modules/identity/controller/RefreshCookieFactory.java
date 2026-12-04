package com.orthonik.backend.modules.identity.controller;

import com.orthonik.backend.modules.identity.security.RefreshTokenProperties;
import com.orthonik.backend.modules.identity.service.IssuedRefreshToken;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

import java.time.Duration;

/**
 * Builds, clears and reads the refresh token cookie, so controllers contain no cookie details.
 * The cookie is HttpOnly (JavaScript cannot read it), Secure, SameSite=Strict, and limited to the auth path.
 */
@Component
@RequiredArgsConstructor
public class RefreshCookieFactory {

    private final RefreshTokenProperties properties;

    public ResponseCookie create(IssuedRefreshToken issued) {
        return builder(issued.token())
                .maxAge(issued.maxAge())
                .build();
    }

    /** Same name and path as the real cookie, otherwise the browser will not remove it. */
    public ResponseCookie clear() {
        return builder("")
                .maxAge(Duration.ZERO)
                .build();
    }

    /** Returns the cookie value, or null when the request has no refresh token cookie. */
    public String read(HttpServletRequest request) {
        Cookie cookie = WebUtils.getCookie(request, properties.cookieName());
        return cookie == null ? null : cookie.getValue();
    }

    private ResponseCookie.ResponseCookieBuilder builder(String value) {
        return ResponseCookie.from(properties.cookieName(), value)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite(properties.cookieSameSite())
                .path(properties.cookiePath());
    }
}