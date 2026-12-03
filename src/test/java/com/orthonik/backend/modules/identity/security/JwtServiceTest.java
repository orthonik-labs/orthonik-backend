package com.orthonik.backend.modules.identity.security;

import com.orthonik.backend.modules.user.dto.UserCredentials;
import com.orthonik.backend.modules.user.entity.UserRole;
import com.orthonik.backend.modules.user.entity.UserStatus;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret-1234";

    private final JwtConfig config = new JwtConfig();
    private final JwtProperties properties = new JwtProperties(SECRET, Duration.ofMinutes(15), "orthonik");
    private final UUID userId = UUID.randomUUID();
    private final UserDetailsImpl user = UserDetailsImpl.from(
            new UserCredentials(userId, "ali@example.com", "hashed-pw", UserRole.USER, UserStatus.ACTIVE));

    @Test
    void generatedToken_carriesIdentityClaimsAndLifetime() {
        String token = serviceWith(Clock.systemUTC()).generateAccessToken(user);

        Jwt jwt = decoder(properties).decode(token);

        assertThat(jwt.getSubject()).isEqualTo(userId.toString());
        assertThat(jwt.getClaimAsString("email")).isEqualTo("ali@example.com");
        assertThat(jwt.getClaimAsString("role")).isEqualTo("USER");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("orthonik");
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void generatedToken_doesNotContainThePasswordHash() {
        String token = serviceWith(Clock.systemUTC()).generateAccessToken(user);

        Jwt jwt = decoder(properties).decode(token);

        assertThat(jwt.getClaims().toString()).doesNotContain("hashed-pw");
        assertThat(jwt.getClaims()).doesNotContainKey("password");
    }

    @Test
    void expiredToken_isRejected() {
        Clock anHourAgo = Clock.fixed(Instant.now().minus(Duration.ofHours(1)), ZoneOffset.UTC);
        String token = serviceWith(anHourAgo).generateAccessToken(user);

        assertThatThrownBy(() -> decoder(properties).decode(token))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void tokenSignedWithAnotherSecret_isRejected() {
        String token = serviceWith(Clock.systemUTC()).generateAccessToken(user);
        JwtProperties otherSecret = new JwtProperties(
                "a-completely-different-secret-0123456789", Duration.ofMinutes(15), "orthonik");

        assertThatThrownBy(() -> decoder(otherSecret).decode(token))
                .isInstanceOf(BadJwtException.class);
    }

    @Test
    void tokenFromAnotherIssuer_isRejected() {
        String token = serviceWith(Clock.systemUTC()).generateAccessToken(user);
        JwtProperties otherIssuer = new JwtProperties(SECRET, Duration.ofMinutes(15), "someone-else");

        assertThatThrownBy(() -> decoder(otherIssuer).decode(token))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void secretShorterThan32Bytes_isRejectedAtStartup() {
        JwtProperties tooShort = new JwtProperties("too-short", Duration.ofMinutes(15), "orthonik");

        assertThatThrownBy(() -> config.jwtEncoder(tooShort))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void properties_toStringDoesNotLeakTheSecret() {
        assertThat(properties.toString()).doesNotContain(SECRET);
    }

    private JwtService serviceWith(Clock clock) {
        return new JwtService(config.jwtEncoder(properties), properties, clock);
    }

    private JwtDecoder decoder(JwtProperties props) {
        return config.jwtDecoder(props);
    }
}