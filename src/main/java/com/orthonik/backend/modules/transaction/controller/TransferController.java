package com.orthonik.backend.modules.transaction.controller;

import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import com.orthonik.backend.modules.transaction.dto.CreateTransferCommand;
import com.orthonik.backend.modules.transaction.dto.TransactionResponse;
import com.orthonik.backend.modules.transaction.dto.TransferRequest;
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
@RequestMapping("/api/v1/transfers")
@RequiredArgsConstructor
public class TransferController {

    private final MoneyMovementService moneyMovementService;

    @PostMapping
    public ResponseEntity<TransactionResponse> transfer(
            @Valid @RequestBody TransferRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @AuthenticationPrincipal UserDetailsImpl principal) {
        TransactionResponse response = moneyMovementService.transfer(new CreateTransferCommand(
                principal.getId(), request.sourceWalletId(), request.destinationWalletId(),
                request.amount(), idempotencyKey));
        return ResponseEntity.created(URI.create("/api/v1/transactions/" + response.id())).body(response);
    }
}