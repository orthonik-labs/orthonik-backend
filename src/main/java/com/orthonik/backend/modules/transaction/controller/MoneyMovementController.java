package com.orthonik.backend.modules.transaction.controller;

import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import com.orthonik.backend.modules.transaction.dto.CreateMovementCommand;
import com.orthonik.backend.modules.transaction.dto.TopUpRequest;
import com.orthonik.backend.modules.transaction.dto.TransactionResponse;
import com.orthonik.backend.modules.transaction.dto.WithdrawalRequest;
import com.orthonik.backend.modules.transaction.service.MoneyMovementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MoneyMovementController {

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final MoneyMovementService moneyMovementService;

    @PostMapping("/top-ups")
    public ResponseEntity<TransactionResponse> topUp(
            @Valid @RequestBody TopUpRequest request,
            @RequestHeader(IDEMPOTENCY_HEADER) String idempotencyKey,
            @AuthenticationPrincipal UserDetailsImpl principal) {
        return created(moneyMovementService.topUp(new CreateMovementCommand(
                principal.getId(), request.walletId(), request.amount(), idempotencyKey)));
    }

    @PostMapping("/withdrawals")
    public ResponseEntity<TransactionResponse> withdraw(
            @Valid @RequestBody WithdrawalRequest request,
            @RequestHeader(IDEMPOTENCY_HEADER) String idempotencyKey,
            @AuthenticationPrincipal UserDetailsImpl principal) {
        return created(moneyMovementService.withdraw(new CreateMovementCommand(
                principal.getId(), request.walletId(), request.amount(), idempotencyKey)));
    }

    private ResponseEntity<TransactionResponse> created(TransactionResponse response) {
        return ResponseEntity.created(URI.create("/api/v1/transactions/" + response.id())).body(response);
    }
}