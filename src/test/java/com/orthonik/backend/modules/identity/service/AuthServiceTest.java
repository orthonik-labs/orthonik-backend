//package com.orthonik.backend.modules.identity.service;
//
//import com.orthonik.backend.modules.identity.dto.LoginRequest;
//import com.orthonik.backend.modules.identity.dto.LoginResponse;
//import com.orthonik.backend.modules.identity.dto.RegisterRequest;
//import com.orthonik.backend.modules.identity.exception.InvalidCredentialsException;
//import com.orthonik.backend.modules.identity.exception.PasswordTooLongException;
//import com.orthonik.backend.modules.identity.security.JwtService;
//import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
//import com.orthonik.backend.modules.user.dto.CreateUserCommand;
//import com.orthonik.backend.modules.user.dto.UserCredentials;
//import com.orthonik.backend.modules.user.dto.UserResponse;
//import com.orthonik.backend.modules.user.entity.UserRole;
//import com.orthonik.backend.modules.user.entity.UserStatus;
//import com.orthonik.backend.modules.user.service.UserService;
//import org.junit.jupiter.api.Test;
//import org.junit.jupiter.api.extension.ExtendWith;
//import org.junit.jupiter.params.ParameterizedTest;
//import org.junit.jupiter.params.provider.MethodSource;
//import org.mockito.ArgumentCaptor;
//import org.mockito.InjectMocks;
//import org.mockito.Mock;
//import org.mockito.junit.jupiter.MockitoExtension;
//import org.springframework.security.authentication.AuthenticationManager;
//import org.springframework.security.authentication.BadCredentialsException;
//import org.springframework.security.authentication.DisabledException;
//import org.springframework.security.authentication.LockedException;
//import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
//import org.springframework.security.core.Authentication;
//import org.springframework.security.core.AuthenticationException;
//import org.springframework.security.crypto.password.PasswordEncoder;
//
//import java.time.Duration;
//import java.time.Instant;
//import java.util.UUID;
//import java.util.stream.Stream;
//
//import static org.assertj.core.api.Assertions.assertThat;
//import static org.assertj.core.api.Assertions.assertThatThrownBy;
//import static org.mockito.ArgumentMatchers.any;
//import static org.mockito.Mockito.verify;
//import static org.mockito.Mockito.verifyNoInteractions;
//import static org.mockito.Mockito.when;
//
//@ExtendWith(MockitoExtension.class)
//class AuthServiceTest {
//
//    @Mock
//    private UserService userService;
//
//    @Mock
//    private PasswordEncoder passwordEncoder;
//
//    @Mock
//    private AuthenticationManager authenticationManager;
//
//    @Mock
//    private JwtService jwtService;
//
//    @InjectMocks
//    private AuthService authService;
//
//    // ---- register ----
//
//    @Test
//    void register_hashesPasswordAndPassesOnlyTheHashToUserModule() {
//        UserResponse expected = userResponse(UUID.randomUUID());
//
//        when(passwordEncoder.encode("S3cret-pass")).thenReturn("hashed-pw");
//        when(userService.createUser(any(CreateUserCommand.class))).thenReturn(expected);
//
//        UserResponse result = authService.register(
//                new RegisterRequest("Ali@Example.com", "S3cret-pass", "Ali Khan"));
//
//        ArgumentCaptor<CreateUserCommand> captor = ArgumentCaptor.forClass(CreateUserCommand.class);
//        verify(userService).createUser(captor.capture());
//        CreateUserCommand command = captor.getValue();
//
//        assertThat(command.email()).isEqualTo("Ali@Example.com");
//        assertThat(command.fullName()).isEqualTo("Ali Khan");
//        assertThat(command.passwordHash()).isEqualTo("hashed-pw").isNotEqualTo("S3cret-pass");
//        assertThat(result).isEqualTo(expected);
//    }
//
//    @Test
//    void register_passwordOf72Bytes_isAccepted() {
//        when(passwordEncoder.encode("a".repeat(72))).thenReturn("hashed-pw");
//        when(userService.createUser(any(CreateUserCommand.class))).thenReturn(userResponse(UUID.randomUUID()));
//
//        UserResponse result = authService.register(
//                new RegisterRequest("ali@example.com", "a".repeat(72), "Ali Khan"));
//
//        assertThat(result.email()).isEqualTo("ali@example.com");
//    }
//
//    @Test
//    void register_shortBengaliPasswordOver72Bytes_isRejected() {
//        // 25 characters, but 3 bytes each in UTF-8 = 75 bytes
//        String password = "\u0985".repeat(25);
//
//        assertThatThrownBy(() -> authService.register(
//                new RegisterRequest("ali@example.com", password, "Ali Khan")))
//                .isInstanceOf(PasswordTooLongException.class);
//
//        verifyNoInteractions(passwordEncoder, userService);
//    }
//
//    @Test
//    void registerRequest_toStringDoesNotLeakPassword() {
//        RegisterRequest request = new RegisterRequest("ali@example.com", "S3cret-pass", "Ali Khan");
//
//        assertThat(request.toString()).doesNotContain("S3cret-pass");
//    }
//
//    // ---- login ----
//
//    @Test
//    void login_validCredentials_returnsBearerToken() {
//        UserDetailsImpl principal = principal();
//        Authentication authenticated =
//                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
//
//        when(authenticationManager.authenticate(any(Authentication.class))).thenReturn(authenticated);
//        when(jwtService.generateAccessToken(principal)).thenReturn("jwt-value");
//        when(jwtService.accessTokenTtl()).thenReturn(Duration.ofMinutes(15));
//
//        LoginResponse response = authService.login(new LoginRequest("ali@example.com", "S3cret-pass"));
//
//        assertThat(response.accessToken()).isEqualTo("jwt-value");
//        assertThat(response.tokenType()).isEqualTo("Bearer");
//        assertThat(response.expiresIn()).isEqualTo(900);
//
//        ArgumentCaptor<Authentication> captor = ArgumentCaptor.forClass(Authentication.class);
//        verify(authenticationManager).authenticate(captor.capture());
//        assertThat(captor.getValue().getPrincipal()).isEqualTo("ali@example.com");
//        assertThat(captor.getValue().getCredentials()).isEqualTo("S3cret-pass");
//    }
//
//    @ParameterizedTest
//    @MethodSource("authenticationFailures")
//    void login_anyAuthenticationFailure_looksTheSameToTheCaller(AuthenticationException failure) {
//        when(authenticationManager.authenticate(any(Authentication.class))).thenThrow(failure);
//
//        assertThatThrownBy(() -> authService.login(new LoginRequest("ali@example.com", "S3cret-pass")))
//                .isInstanceOf(InvalidCredentialsException.class)
//                .hasMessage("Invalid email or password");
//
//        verifyNoInteractions(jwtService);
//    }
//
//    static Stream<AuthenticationException> authenticationFailures() {
//        return Stream.of(
//                new BadCredentialsException("bad credentials"),
//                new LockedException("frozen"),
//                new DisabledException("closed"));
//    }
//
//    @Test
//    void loginResponse_toStringDoesNotLeakToken() {
//        LoginResponse response = new LoginResponse("jwt-value", "Bearer", 900);
//
//        assertThat(response.toString()).doesNotContain("jwt-value");
//    }
//
//    // ---- current user ----
//
//    @Test
//    void getCurrentUser_returnsUserFromUserModule() {
//        UUID id = UUID.randomUUID();
//        UserResponse expected = userResponse(id);
//        when(userService.getById(id)).thenReturn(expected);
//
//        assertThat(authService.getCurrentUser(id)).isEqualTo(expected);
//    }
//
//    private UserDetailsImpl principal() {
//        return UserDetailsImpl.from(new UserCredentials(
//                UUID.randomUUID(), "ali@example.com", "hashed-pw", UserRole.USER, UserStatus.ACTIVE));
//    }
//
//    private UserResponse userResponse(UUID id) {
//        return new UserResponse(id, "ali@example.com", "Ali Khan",
//                UserRole.USER, UserStatus.ACTIVE, Instant.now());
//    }
//}