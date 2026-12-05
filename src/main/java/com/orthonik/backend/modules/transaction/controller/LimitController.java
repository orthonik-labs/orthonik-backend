package com.orthonik.backend.modules.transaction.controller;

import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import com.orthonik.backend.modules.transaction.dto.LimitsResponse;
import com.orthonik.backend.modules.transaction.service.LimitService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/limits")
@RequiredArgsConstructor
public class LimitController {

    private final LimitService limitService;

    @GetMapping
    public LimitsResponse getToday(@AuthenticationPrincipal UserDetailsImpl principal) {
        return limitService.getToday(principal.getId());
    }
}