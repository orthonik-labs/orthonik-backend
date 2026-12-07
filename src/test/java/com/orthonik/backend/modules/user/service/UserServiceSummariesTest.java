package com.orthonik.backend.modules.user.service;

import com.orthonik.backend.modules.user.dto.UserSummary;
import com.orthonik.backend.modules.user.entity.User;
import com.orthonik.backend.modules.user.mapper.UserMapper;
import com.orthonik.backend.modules.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceSummariesTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserMapper userMapper;
    @Mock
    private User user;

    @Test
    void returnsNothingAndSkipsTheDatabaseForNoIds() {
        UserService service = new UserService(userRepository, userMapper);

        assertThat(service.findSummariesByIds(Set.of())).isEmpty();
        verifyNoInteractions(userRepository);
    }

    @Test
    void mapsUsersToSummaries() {
        UUID id = UUID.randomUUID();
        when(user.getId()).thenReturn(id);
        when(user.getFullName()).thenReturn("Bob Karim");
        when(user.getEmail()).thenReturn("bob@example.com");
        when(userRepository.findAllById(Set.of(id))).thenReturn(List.of(user));
        UserService service = new UserService(userRepository, userMapper);

        List<UserSummary> result = service.findSummariesByIds(Set.of(id));

        assertThat(result).containsExactly(new UserSummary(id, "Bob Karim", "bob@example.com"));
        verify(userRepository).findAllById(Set.of(id));
    }
}