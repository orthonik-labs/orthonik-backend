package com.orthonik.backend.modules.user.service;

import com.orthonik.backend.modules.user.dto.CreateUserCommand;
import com.orthonik.backend.modules.user.dto.UserCredentials;
import com.orthonik.backend.modules.user.dto.UserResponse;
import com.orthonik.backend.modules.user.dto.UserSummary;
import com.orthonik.backend.modules.user.entity.User;
import com.orthonik.backend.modules.user.exception.EmailAlreadyExistsException;
import com.orthonik.backend.modules.user.exception.UserNotFoundException;
import com.orthonik.backend.modules.user.mapper.UserMapper;
import com.orthonik.backend.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;

    /**
     * Creates a user. The password must already be hashed by the caller.
     * New users get role USER and status ACTIVE.
     */
    @Transactional
    public UserResponse createUser(CreateUserCommand command) {
        String normalizedEmail = normalizeEmail(command.email());

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new EmailAlreadyExistsException();
        }

        User user = User.builder()
                .email(normalizedEmail)
                .passwordHash(command.passwordHash())
                .fullName(command.fullName().trim())
                .build();

        try {
            User saved = userRepository.saveAndFlush(user);
            return userMapper.toResponse(saved);
        } catch (DataIntegrityViolationException e) {
            throw new EmailAlreadyExistsException();
        }
    }

    @Transactional(readOnly = true)
    public UserResponse getById(UUID id) {
        return userRepository.findById(id)
                .map(userMapper::toResponse)
                .orElseThrow(UserNotFoundException::new);
    }

    @Transactional(readOnly = true)
    public UserResponse getByEmail(String email) {
        return userRepository.findByEmail(normalizeEmail(email))
                .map(userMapper::toResponse)
                .orElseThrow(UserNotFoundException::new);
    }

    /** Batch lookup. Unknown ids are skipped. */
    @Transactional(readOnly = true)
    public List<UserSummary> findSummariesByIds(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return userRepository.findAllById(ids).stream()
                .map(user -> new UserSummary(user.getId(), user.getFullName(), user.getEmail()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<UserCredentials> findCredentialsByEmail(String email) {
        return userRepository.findByEmail(normalizeEmail(email))
                .map(user -> new UserCredentials(
                        user.getId(),
                        user.getEmail(),
                        user.getPasswordHash(),
                        user.getRole(),
                        user.getStatus()));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}