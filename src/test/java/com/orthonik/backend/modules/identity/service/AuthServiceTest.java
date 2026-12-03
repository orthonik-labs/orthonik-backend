package com.orthonik.backend.modules.identity.service;

import com.orthonik.backend.modules.identity.dto.RegisterRequest;
import com.orthonik.backend.modules.identity.exception.PasswordTooLongException;
import com.orthonik.backend.modules.user.dto.CreateUserCommand;
import com.orthonik.backend.modules.user.dto.UserResponse;
import com.orthonik.backend.modules.user.entity.UserRole;
import com.orthonik.backend.modules.user.entity.UserStatus;
import com.orthonik.backend.modules.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserService userService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AuthService authService;

    @Test
    void register_hashesPasswordAndPassesOnlyTheHashToUserModule() {
        UserResponse expected = new UserResponse(
                UUID.randomUUID(), "ali@example.com", "Ali Khan",
                UserRole.USER, UserStatus.ACTIVE, Instant.now());

        when(passwordEncoder.encode("S3cret-pass")).thenReturn("hashed-pw");
        when(userService.createUser(any(CreateUserCommand.class))).thenReturn(expected);

        UserResponse result = authService.register(
                new RegisterRequest("Ali@Example.com", "S3cret-pass", "Ali Khan"));

        ArgumentCaptor<CreateUserCommand> captor = ArgumentCaptor.forClass(CreateUserCommand.class);
        verify(userService).createUser(captor.capture());
        CreateUserCommand command = captor.getValue();

        assertThat(command.email()).isEqualTo("Ali@Example.com");
        assertThat(command.fullName()).isEqualTo("Ali Khan");
        assertThat(command.passwordHash()).isEqualTo("hashed-pw").isNotEqualTo("S3cret-pass");
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void register_passwordOf72Bytes_isAccepted() {
        when(passwordEncoder.encode("a".repeat(72))).thenReturn("hashed-pw");
        when(userService.createUser(any(CreateUserCommand.class)))
                .thenReturn(new UserResponse(UUID.randomUUID(), "ali@example.com", "Ali Khan",
                        UserRole.USER, UserStatus.ACTIVE, Instant.now()));

        UserResponse result = authService.register(
                new RegisterRequest("ali@example.com", "a".repeat(72), "Ali Khan"));

        assertThat(result.email()).isEqualTo("ali@example.com");
    }

    @Test
    void register_shortBengaliPasswordOver72Bytes_isRejected() {
        // 25 characters, but 3 bytes each in UTF-8 = 75 bytes
        String password = "\u0985".repeat(25);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("ali@example.com", password, "Ali Khan")))
                .isInstanceOf(PasswordTooLongException.class);

        verifyNoInteractions(passwordEncoder, userService);
    }

    @Test
    void registerRequest_toStringDoesNotLeakPassword() {
        RegisterRequest request = new RegisterRequest("ali@example.com", "S3cret-pass", "Ali Khan");

        assertThat(request.toString()).doesNotContain("S3cret-pass");
    }
}