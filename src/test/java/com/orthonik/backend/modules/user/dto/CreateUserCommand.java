package com.orthonik.backend.modules.user.dto;

/**
 * Internal input for creating a user, sent by other modules (for example identity).
 * The password is already hashed. Validation happens earlier, on the HTTP request DTO.
 */
public record CreateUserCommand(
        String email,
        String passwordHash,
        String fullName
) {
}