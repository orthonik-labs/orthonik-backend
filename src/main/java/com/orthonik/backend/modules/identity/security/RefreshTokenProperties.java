package com.orthonik.backend.modules.identity.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Refresh token settings from application.yml (app.security.refresh-token.*).
 * Cookie attributes are secure by default. Turn cookie-secure off only for local HTTP development.
 */
@ConfigurationProperties(prefix = "app.security.refresh-token")
public record RefreshTokenProperties(

        /** A token stops working after this long without being used. */
        @DefaultValue("7d")
        Duration ttl,

        /** Hard limit for one login session, however often it is refreshed. */
        @DefaultValue("30d")
        Duration sessionTtl,

        @DefaultValue("refresh_token")
        String cookieName,

        @DefaultValue("true")
        boolean cookieSecure,

        @DefaultValue("Strict")
        String cookieSameSite,

        /** The browser sends the cookie only to URLs under this path. */
        @DefaultValue("/api/v1/auth")
        String cookiePath
) {
}