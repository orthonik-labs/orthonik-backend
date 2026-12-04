package com.orthonik.backend.modules.wallet.controller;

import com.orthonik.backend.common.response.PageResponse;
import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import com.orthonik.backend.modules.wallet.dto.CreateWalletCommand;
import com.orthonik.backend.modules.wallet.dto.CreateWalletRequest;
import com.orthonik.backend.modules.wallet.dto.WalletResponse;
import com.orthonik.backend.modules.wallet.service.WalletService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/wallets")
@RequiredArgsConstructor
public class WalletController {

    private final WalletService walletService;

    @PostMapping
    public ResponseEntity<WalletResponse> create(@Valid @RequestBody CreateWalletRequest request,
                                                 @AuthenticationPrincipal UserDetailsImpl principal) {
        WalletResponse wallet = walletService.create(
                new CreateWalletCommand(principal.getId(), request.currency()));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(wallet.id())
                .toUri();
        return ResponseEntity.created(location).body(wallet);
    }

    @GetMapping
    public PageResponse<WalletResponse> list(@PageableDefault(size = 20) Pageable pageable,
                                             @AuthenticationPrincipal UserDetailsImpl principal) {
        return walletService.list(principal.getId(), pageable);
    }

    @GetMapping("/{id}")
    public WalletResponse getById(@PathVariable UUID id,
                                  @AuthenticationPrincipal UserDetailsImpl principal) {
        return walletService.getById(id, principal.getId());
    }
}
