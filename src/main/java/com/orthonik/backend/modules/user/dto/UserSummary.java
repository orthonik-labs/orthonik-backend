package com.orthonik.backend.modules.user.dto;

import java.util.UUID;

/** Minimal public view of a user, for other modules that show who someone is. */
public record UserSummary(
        UUID id,
        String fullName,
        String email
) {
}