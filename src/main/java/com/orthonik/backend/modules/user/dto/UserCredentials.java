package com.orthonik.backend.modules.user.dto;

import com.orthonik.backend.modules.user.entity.UserRole;
import com.orthonik.backend.modules.user.entity.UserStatus;

import java.util.UUID;

/**
 * Internal view for the identity module, used only to check a login.
 * Contains the password hash, so it must never be returned from an API or logged.
 */
public record UserCredentials(
        UUID id,
        String email,
        String passwordHash,
        UserRole role,
        UserStatus status
) {

    @Override
    public String toString() {
        return "UserCredentials[id=" + id + ", role=" + role + ", status=" + status + "]";
    }
}
