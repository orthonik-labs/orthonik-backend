package com.orthonik.backend.modules.wallet.service;

import com.orthonik.backend.common.response.PageResponse;
import com.orthonik.backend.modules.wallet.dto.CreateWalletCommand;
import com.orthonik.backend.modules.wallet.dto.WalletResponse;
import com.orthonik.backend.modules.wallet.entity.Wallet;
import com.orthonik.backend.modules.wallet.entity.WalletCurrency;
import com.orthonik.backend.modules.wallet.exception.UnsupportedCurrencyException;
import com.orthonik.backend.modules.wallet.exception.WalletAlreadyExistsException;
import com.orthonik.backend.modules.wallet.exception.WalletNotFoundException;
import com.orthonik.backend.modules.wallet.mapper.WalletMapper;
import com.orthonik.backend.modules.wallet.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WalletService {

    private static final String USER_CURRENCY_CONSTRAINT = "uq_wallet_user_currency";
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "currency");

    private final WalletRepository walletRepository;
    private final WalletMapper walletMapper;

    @Transactional
    public WalletResponse create(CreateWalletCommand command) {
        if (!WalletCurrency.isSupported(command.currency())) {
            throw new UnsupportedCurrencyException(command.currency());
        }
        try {
            // flush now so a duplicate fails here; the unique constraint also covers concurrent requests
            Wallet wallet = walletRepository.saveAndFlush(Wallet.open(command.userId(), command.currency()));
            return walletMapper.toResponse(wallet);
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation
                    && USER_CURRENCY_CONSTRAINT.equalsIgnoreCase(violation.getConstraintName())) {
                throw new WalletAlreadyExistsException(command.currency());
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<WalletResponse> list(UUID userId, Pageable pageable) {
        return PageResponse.from(walletRepository.findByUserId(userId, restrict(pageable))
                .map(walletMapper::toResponse));
    }

    @Transactional(readOnly = true)
    public WalletResponse getById(UUID walletId, UUID userId) {
        return walletRepository.findByIdAndUserId(walletId, userId)
                .map(walletMapper::toResponse)
                .orElseThrow(WalletNotFoundException::new);
    }

    /** Caps the page size and drops unknown sort fields. Default order is newest first. */
    private Pageable restrict(Pageable pageable) {
        Sort sort = Sort.by(pageable.getSort().stream()
                .filter(order -> SORTABLE_FIELDS.contains(order.getProperty()))
                .toList());
        if (sort.isUnsorted()) {
            sort = Sort.by(Sort.Direction.DESC, "createdAt");
        }
        return PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE), sort);
    }
}
