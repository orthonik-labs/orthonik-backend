//package com.orthonik.backend.modules.identity.controller;
//
//import com.orthonik.backend.common.exception.GlobalExceptionHandler;
//import com.orthonik.backend.modules.identity.dto.LoginRequest;
//import com.orthonik.backend.modules.identity.dto.LoginResponse;
//import com.orthonik.backend.modules.identity.dto.RegisterRequest;
//import com.orthonik.backend.modules.identity.exception.InvalidCredentialsException;
//import com.orthonik.backend.modules.identity.service.AuthService;
//import com.orthonik.backend.modules.user.dto.UserResponse;
//import com.orthonik.backend.modules.user.entity.UserRole;
//import com.orthonik.backend.modules.user.entity.UserStatus;
//import com.orthonik.backend.modules.user.exception.EmailAlreadyExistsException;
//import org.junit.jupiter.api.BeforeEach;
//import org.junit.jupiter.api.Test;
//import org.junit.jupiter.api.extension.ExtendWith;
//import org.mockito.Mock;
//import org.mockito.junit.jupiter.MockitoExtension;
//import org.springframework.http.MediaType;
//import org.springframework.test.web.servlet.MockMvc;
//import org.springframework.test.web.servlet.setup.MockMvcBuilders;
//
//import java.time.Instant;
//import java.util.UUID;
//
//import static org.mockito.ArgumentMatchers.any;
//import static org.mockito.Mockito.never;
//import static org.mockito.Mockito.verify;
//import static org.mockito.Mockito.when;
//import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
//import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
//import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
//
//@ExtendWith(MockitoExtension.class)
//class AuthControllerTest {
//
//    @Mock
//    private AuthService authService;
//
//    @Mock
//    private RefreshCookieFactory refreshCookie;
//
//    private MockMvc mockMvc;
//
//    @BeforeEach
//    void setUp() {
//        mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(authService))
//                .setControllerAdvice(new GlobalExceptionHandler())
//                .build();
//    }
//
//    // ---- register ----
//
//    @Test
//    void register_validRequest_returns201WithoutAnyPasswordField() throws Exception {
//        when(authService.register(any(RegisterRequest.class))).thenReturn(new UserResponse(
//                UUID.randomUUID(), "ali@example.com", "Ali Khan",
//                UserRole.USER, UserStatus.ACTIVE, Instant.now()));
//
//        mockMvc.perform(post("/api/v1/auth/register")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(registerBody("ali@example.com", "S3cret-pass", "Ali Khan")))
//                .andExpect(status().isCreated())
//                .andExpect(jsonPath("$.email").value("ali@example.com"))
//                .andExpect(jsonPath("$.role").value("USER"))
//                .andExpect(jsonPath("$.status").value("ACTIVE"))
//                .andExpect(jsonPath("$.password").doesNotExist())
//                .andExpect(jsonPath("$.passwordHash").doesNotExist());
//    }
//
//    @Test
//    void register_invalidEmail_returns400WithEmailDetail() throws Exception {
//        mockMvc.perform(post("/api/v1/auth/register")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(registerBody("not-an-email", "S3cret-pass", "Ali Khan")))
//                .andExpect(status().isBadRequest())
//                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
//                .andExpect(jsonPath("$.details[?(@.field=='email')]").exists());
//
//        verify(authService, never()).register(any());
//    }
//
//    @Test
//    void register_shortPassword_returns400WithPasswordDetail() throws Exception {
//        mockMvc.perform(post("/api/v1/auth/register")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(registerBody("ali@example.com", "short", "Ali Khan")))
//                .andExpect(status().isBadRequest())
//                .andExpect(jsonPath("$.details[?(@.field=='password')]").exists());
//
//        verify(authService, never()).register(any());
//    }
//
//    @Test
//    void register_blankFullName_returns400WithFullNameDetail() throws Exception {
//        mockMvc.perform(post("/api/v1/auth/register")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(registerBody("ali@example.com", "S3cret-pass", "   ")))
//                .andExpect(status().isBadRequest())
//                .andExpect(jsonPath("$.details[?(@.field=='fullName')]").exists());
//    }
//
//    @Test
//    void register_duplicateEmail_returns409() throws Exception {
//        when(authService.register(any(RegisterRequest.class))).thenThrow(new EmailAlreadyExistsException());
//
//        mockMvc.perform(post("/api/v1/auth/register")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(registerBody("ali@example.com", "S3cret-pass", "Ali Khan")))
//                .andExpect(status().isConflict())
//                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
//    }
//
//    // ---- login ----
//
//    @Test
//    void login_validRequest_returns200WithBearerToken() throws Exception {
//        when(authService.login(any(LoginRequest.class)))
//                .thenReturn(new LoginResponse("jwt-value", "Bearer", 900));
//
//        mockMvc.perform(post("/api/v1/auth/login")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(loginBody("ali@example.com", "S3cret-pass")))
//                .andExpect(status().isOk())
//                .andExpect(jsonPath("$.accessToken").value("jwt-value"))
//                .andExpect(jsonPath("$.tokenType").value("Bearer"))
//                .andExpect(jsonPath("$.expiresIn").value(900));
//    }
//
//    @Test
//    void login_blankPassword_returns400() throws Exception {
//        mockMvc.perform(post("/api/v1/auth/login")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(loginBody("ali@example.com", "")))
//                .andExpect(status().isBadRequest())
//                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
//                .andExpect(jsonPath("$.details[?(@.field=='password')]").exists());
//
//        verify(authService, never()).login(any());
//    }
//
//    @Test
//    void login_invalidCredentials_returns401WithGenericMessage() throws Exception {
//        when(authService.login(any(LoginRequest.class))).thenThrow(new InvalidCredentialsException());
//
//        mockMvc.perform(post("/api/v1/auth/login")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(loginBody("ali@example.com", "wrong-pass")))
//                .andExpect(status().isUnauthorized())
//                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
//                .andExpect(jsonPath("$.message").value("Invalid email or password"));
//    }
//
//    private String registerBody(String email, String password, String fullName) {
//        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"fullName\":\"" + fullName + "\"}";
//    }
//
//    private String loginBody(String email, String password) {
//        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
//    }
//}