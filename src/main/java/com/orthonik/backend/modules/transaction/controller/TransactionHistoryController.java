package com.orthonik.backend.modules.transaction.controller;

import com.orthonik.backend.common.response.PageResponse;
import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import com.orthonik.backend.modules.transaction.dto.TransactionHistoryItemResponse;
import com.orthonik.backend.modules.transaction.entity.TransactionStatus;
import com.orthonik.backend.modules.transaction.entity.TransactionType;
import com.orthonik.backend.modules.transaction.service.TransactionHistoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/transactions")
@RequiredArgsConstructor
public class TransactionHistoryController {

    private final TransactionHistoryService historyService;

    @GetMapping
    public PageResponse<TransactionHistoryItemResponse> list(
            @AuthenticationPrincipal UserDetailsImpl principal,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) String currency,
            Pageable pageable) {
        return historyService.list(principal.getId(), from, to, type, status, currency, pageable);
    }
}