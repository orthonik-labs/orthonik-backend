package com.orthonik.backend.modules.identity.controller;

import com.orthonik.backend.modules.identity.dto.LoginRequest;
import com.orthonik.backend.modules.identity.dto.LoginResponse;
import com.orthonik.backend.modules.identity.dto.RegisterRequest;
import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import com.orthonik.backend.modules.identity.service.AuthService;
import com.orthonik.backend.modules.user.dto.UserResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    /** Who am I: needs a valid access token. Also a handy way to check a token by hand. */
    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal UserDetailsImpl principal) {
        return authService.getCurrentUser(principal.getId());
    }
}