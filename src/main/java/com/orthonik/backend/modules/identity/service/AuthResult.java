package com.orthonik.backend.modules.identity.service;

import com.orthonik.backend.modules.identity.dto.LoginResponse;

/**
 * What login and refresh produce: the access token for the response body,
 * and the refresh token for the cookie.
 */
public record AuthResult(LoginResponse response, IssuedRefreshToken refreshToken) {
}