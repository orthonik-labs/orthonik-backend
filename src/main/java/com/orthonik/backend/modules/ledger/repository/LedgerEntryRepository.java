package com.orthonik.backend.modules.ledger.repository;

import com.orthonik.backend.modules.ledger.entity.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {
}