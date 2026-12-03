package com.orthonik.backend.modules.identity.security;

import com.orthonik.backend.modules.user.dto.UserCredentials;
import com.orthonik.backend.modules.user.entity.UserStatus;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class UserDetailsImpl implements UserDetails {

    private final UUID id;
    private final String email;
    private final String passwordHash;
    private final String role;
    private final boolean enabled;
    private final boolean accountNonLocked;

    private UserDetailsImpl(UUID id, String email, String passwordHash, String role,
        boolean enabled, boolean accountNonLocked) {
        this.id = Objects.requireNonNull(id);
        this.email = Objects.requireNonNull(email);
        this.passwordHash = passwordHash;
        this.role = Objects.requireNonNull(role);
        this.enabled = enabled;
        this.accountNonLocked = accountNonLocked;
    }

    public static UserDetailsImpl from(UserCredentials credentials) {
        return new UserDetailsImpl(
                credentials.id(),
                credentials.email(),
                credentials.passwordHash(),
                credentials.role().name(),
                credentials.status() != UserStatus.CLOSED,
                credentials.status() != UserStatus.FROZEN
        );
    }

    public static UserDetailsImpl fromClaims(UUID id, String email, String role) {
        return  new UserDetailsImpl(id, email, null, role, true, true);
    }

    public UUID getId() {
        return id;
    }

    public String getRole() {
        return role;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Override
    public @Nullable String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return accountNonLocked;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public boolean equals(Object o) {
        if(this == o) return true;
        if(!(o instanceof UserDetailsImpl other)) return false;
        return id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    // never print the password hash
    @Override
    public String toString() {
        return "UserDetailsImpl[id=" + id + ", role=" + role + "]";
    }
}
