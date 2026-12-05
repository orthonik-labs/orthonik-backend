package com.orthonik.backend.modules.ledger.service;

import com.orthonik.backend.modules.ledger.dto.RecordEntriesCommand;
import com.orthonik.backend.modules.ledger.entity.EntryDirection;
import com.orthonik.backend.modules.ledger.entity.LedgerEntry;
import com.orthonik.backend.modules.ledger.repository.LedgerEntryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class LedgerService {

    private final LedgerEntryRepository ledgerEntryRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(RecordEntriesCommand command) {
        ledgerEntryRepository.saveAll(List.of(
                LedgerEntry.of(command.transactionId(), command.debitWalletId(), EntryDirection.DEBIT,
                        command.amount(), command.debitBalanceAfter()),
                LedgerEntry.of(command.transactionId(), command.creditWalletId(), EntryDirection.CREDIT,
                        command.amount(), command.creditBalanceAfter())));
    }
}