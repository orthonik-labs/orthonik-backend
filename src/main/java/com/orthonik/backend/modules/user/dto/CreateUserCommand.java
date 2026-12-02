package com.orthonik.backend.modules.user.dto;

public record CreateUserCommand(
        String email,
        String passwordHash,
        String fullName) {}