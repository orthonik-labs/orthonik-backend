package com.orthonik.backend.modules.identity.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Turns a verified JWT into the authenticated user. Controllers can then use
 * {@code @AuthenticationPrincipal UserDetailsImpl principal}.
 */
@Component
public class JwtPrincipalConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        try {
            UserDetailsImpl principal = UserDetailsImpl.fromClaims(
                    UUID.fromString(jwt.getSubject()),
                    jwt.getClaimAsString("email"),
                    jwt.getClaimAsString("role"));
            return UsernamePasswordAuthenticationToken.authenticated(principal, jwt, principal.getAuthorities());
        } catch (RuntimeException e) {
            // missing or malformed claims: treat as an invalid token (401), not a server error
            throw new InvalidBearerTokenException("Token has invalid claims", e);
        }
    }
}