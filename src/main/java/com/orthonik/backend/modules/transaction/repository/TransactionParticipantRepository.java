package com.orthonik.backend.modules.transaction.repository;

import com.orthonik.backend.modules.transaction.entity.TransactionParticipant;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionParticipantRepository extends JpaRepository<TransactionParticipant, Long> {
}