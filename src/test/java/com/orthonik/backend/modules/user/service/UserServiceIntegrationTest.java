package com.orthonik.backend.modules.user.service;

import com.orthonik.backend.TestcontainersConfiguration;
import com.orthonik.backend.modules.user.dto.CreateUserCommand;
import com.orthonik.backend.modules.user.dto.UserCredentials;
import com.orthonik.backend.modules.user.dto.UserResponse;
import com.orthonik.backend.modules.user.entity.User;
import com.orthonik.backend.modules.user.entity.UserRole;
import com.orthonik.backend.modules.user.entity.UserStatus;
import com.orthonik.backend.modules.user.exception.EmailAlreadyExistsException;
import com.orthonik.backend.modules.user.exception.UserNotFoundException;
import com.orthonik.backend.modules.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs against a real PostgreSQL (Testcontainers) with the real Flyway schema,
 * so it also proves the User entity matches the users table.
 * Each test is rolled back automatically.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class UserServiceIntegrationTest {

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

    @Test
    void createUser_persistsRowWithDefaults() {
        UserResponse response = createUser("ali@example.com");

        assertThat(response.id()).isNotNull();
        assertThat(response.email()).isEqualTo("ali@example.com");
        assertThat(response.fullName()).isEqualTo("Ali Khan");
        assertThat(response.role()).isEqualTo(UserRole.USER);
        assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(response.createdAt()).isNotNull();

        User stored = userRepository.findByEmail("ali@example.com").orElseThrow();
        assertThat(stored.getPasswordHash()).isEqualTo("hashed-pw");
    }

    @Test
    void createUser_sameEmailDifferentCase_throwsEmailAlreadyExists() {
        createUser("ali@example.com");

        assertThatThrownBy(() -> createUser("ali@example.com"))
                .isInstanceOf(EmailAlreadyExistsException.class);
    }

    @Test
    void database_rejectsDuplicateEmail() {
        userRepository.saveAndFlush(newUser("dup@example.com"));

        assertThatThrownBy(() -> userRepository.saveAndFlush(newUser("dup@example.com")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void getByEmail_ignoresCaseAndSurroundingSpaces() {
        UserResponse created = createUser("ali@example.com");

        UserResponse found = userService.getByEmail("  ALI@Example.com ");

        assertThat(found.id()).isEqualTo(created.id());
    }

    @Test
    void getById_unknownId_throwsUserNotFound() {
        assertThatThrownBy(() -> userService.getById(UUID.randomUUID()))
                .isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void findCredentialsByEmail_returnsStoredHash() {
        UserResponse created = createUser("ali@example.com");

        Optional<UserCredentials> credentials = userService.findCredentialsByEmail("Ali@Example.com");

        assertThat(credentials).isPresent();
        assertThat(credentials.get().id()).isEqualTo(created.id());
        assertThat(credentials.get().passwordHash()).isEqualTo("hashed-pw");
    }

    private UserResponse createUser(String email) {
        return userService.createUser(new CreateUserCommand(email, "hashed-pw", "Ali Khan"));
    }

    private User newUser(String email) {
        return User.builder()
                .email(email)
                .passwordHash("hashed-pw")
                .fullName("Test User")
                .build();
    }
}