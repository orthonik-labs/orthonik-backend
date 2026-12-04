package com.orthonik.backend.modules.identity.controller;

import com.orthonik.backend.modules.identity.security.RefreshTokenProperties;
import com.orthonik.backend.modules.identity.service.IssuedRefreshToken;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class RefreshCookieFactoryTest {

    @Test
    void create_buildsAHardenedCookie() {
        ResponseCookie cookie = factory(true).create(new IssuedRefreshToken("abc123", Duration.ofDays(7)));

        assertThat(cookie.getName()).isEqualTo("refresh_token");
        assertThat(cookie.getValue()).isEqualTo("abc123");
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("Strict");
        assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
        assertThat(cookie.getMaxAge()).isEqualTo(Duration.ofDays(7));
        assertThat(cookie.toString()).contains("HttpOnly").contains("Secure").contains("SameSite=Strict");
    }

    @Test
    void create_secureFlagFollowsTheSetting() {
        ResponseCookie cookie = factory(false).create(new IssuedRefreshToken("abc123", Duration.ofDays(7)));

        assertThat(cookie.isSecure()).isFalse();
        assertThat(cookie.isHttpOnly()).isTrue();
    }

    @Test
    void clear_hasTheSameNameAndPathSoTheBrowserRemovesIt() {
        ResponseCookie cookie = factory(true).clear();

        assertThat(cookie.getName()).isEqualTo("refresh_token");
        assertThat(cookie.getValue()).isEmpty();
        assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
        assertThat(cookie.getMaxAge()).isEqualTo(Duration.ZERO);
        assertThat(cookie.isHttpOnly()).isTrue();
    }

    @Test
    void read_returnsTheCookieValue() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("other", "x"), new Cookie("refresh_token", "abc123"));

        assertThat(factory(true).read(request)).isEqualTo("abc123");
    }

    @Test
    void read_withoutTheCookie_returnsNull() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("other", "x"));

        assertThat(factory(true).read(request)).isNull();
    }

    @Test
    void read_requestWithoutAnyCookies_returnsNull() {
        assertThat(factory(true).read(new MockHttpServletRequest())).isNull();
    }

    private RefreshCookieFactory factory(boolean secure) {
        return new RefreshCookieFactory(new RefreshTokenProperties(
                Duration.ofDays(7), Duration.ofDays(30), "refresh_token", secure, "Strict", "/api/v1/auth"));
    }
}