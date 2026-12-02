package com.orthonik.backend.modules.user.service;

import com.orthonik.backend.modules.user.dto.CreateUserCommand;
import com.orthonik.backend.modules.user.dto.UserResponse;
import com.orthonik.backend.modules.user.entity.User;
import com.orthonik.backend.modules.user.entity.UserRole;
import com.orthonik.backend.modules.user.entity.UserStatus;
import com.orthonik.backend.modules.user.exception.EmailAlreadyExistsException;
import com.orthonik.backend.modules.user.mapper.UserMapper;
import com.orthonik.backend.modules.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserMapper userMapper;

    @InjectMocks
    private UserService userService;

    @Test
    void createUser_normalizesInputAndSavesActiveUser() {
        UserResponse expected = new UserResponse(
                UUID.randomUUID(), "ali@example.com", "Ali Khan",
                UserRole.USER, UserStatus.ACTIVE, Instant.now());

        when(userRepository.existsByEmail("ali@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userMapper.toResponse(any(User.class))).thenReturn(expected);

        UserResponse result = userService.createUser(
                new CreateUserCommand("  Ali@Example.COM ", "hashed-pw", "  Ali Khan "));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User saved = captor.getValue();

        assertThat(saved.getEmail()).isEqualTo("ali@example.com");
        assertThat(saved.getFullName()).isEqualTo("Ali Khan");
        assertThat(saved.getPasswordHash()).isEqualTo("hashed-pw");
        assertThat(saved.getRole()).isEqualTo(UserRole.USER);
        assertThat(saved.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void createUser_duplicateEmail_throwsAndDoesNotSave() {
        when(userRepository.existsByEmail("ali@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(
                new CreateUserCommand("Ali@Example.com", "hashed-pw", "Ali Khan")))
                .isInstanceOf(EmailAlreadyExistsException.class);

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void createUser_uniqueConstraintRace_throwsEmailAlreadyExists() {
        when(userRepository.existsByEmail("ali@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThatThrownBy(() -> userService.createUser(
                new CreateUserCommand("ali@example.com", "hashed-pw", "Ali Khan")))
                .isInstanceOf(EmailAlreadyExistsException.class);
    }
}