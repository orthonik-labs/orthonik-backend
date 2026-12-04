package com.orthonik.backend.modules.identity.security;

import com.orthonik.backend.modules.user.dto.UserCredentials;
import com.orthonik.backend.modules.user.entity.UserRole;
import com.orthonik.backend.modules.user.entity.UserStatus;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserDetailsImplTest {

    private final UUID id = UUID.randomUUID();

    @Test
    void from_activeUser_isEnabledAndUnlockedWithRoleAuthority() {
        UserDetailsImpl user = UserDetailsImpl.from(credentials(UserRole.ADMIN, UserStatus.ACTIVE));

        assertThat(user.getId()).isEqualTo(id);
        assertThat(user.getUsername()).isEqualTo("ali@example.com");
        assertThat(user.getPassword()).isEqualTo("hashed-pw");
        assertThat(user.getRole()).isEqualTo("ADMIN");
        assertThat(user.isEnabled()).isTrue();
        assertThat(user.isAccountNonLocked()).isTrue();
        assertThat(user.getAuthorities()).extracting("authority").containsExactly("ROLE_ADMIN");
    }

    @Test
    void from_frozenUser_isLocked() {
        UserDetailsImpl user = UserDetailsImpl.from(credentials(UserRole.USER, UserStatus.FROZEN));

        assertThat(user.isAccountNonLocked()).isFalse();
        assertThat(user.isEnabled()).isTrue();
    }

    @Test
    void from_closedUser_isDisabled() {
        UserDetailsImpl user = UserDetailsImpl.from(credentials(UserRole.USER, UserStatus.CLOSED));

        assertThat(user.isEnabled()).isFalse();
    }

    @Test
    void fromClaims_hasNoPasswordAndIsUsable() {
        UserDetailsImpl user = UserDetailsImpl.fromClaims(id, "ali@example.com", "USER");

        assertThat(user.getPassword()).isNull();
        assertThat(user.getAuthorities()).extracting("authority").containsExactly("ROLE_USER");
        assertThat(user.isEnabled()).isTrue();
        assertThat(user.isAccountNonLocked()).isTrue();
    }

    @Test
    void fromClaims_missingRole_isRejected() {
        assertThatThrownBy(() -> UserDetailsImpl.fromClaims(id, "ali@example.com", null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void usersWithTheSameIdAreEqual() {
        UserDetailsImpl first = UserDetailsImpl.fromClaims(id, "ali@example.com", "USER");
        UserDetailsImpl second = UserDetailsImpl.from(credentials(UserRole.USER, UserStatus.ACTIVE));

        assertThat(first).isEqualTo(second).hasSameHashCodeAs(second);
    }

    @Test
    void toString_doesNotLeakPasswordHash() {
        UserDetailsImpl user = UserDetailsImpl.from(credentials(UserRole.USER, UserStatus.ACTIVE));

        assertThat(user.toString()).doesNotContain("hashed-pw");
    }

    private UserCredentials credentials(UserRole role, UserStatus status) {
        return new UserCredentials(id, "ali@example.com", "hashed-pw", role, status);
    }
}