package com.orthonik.backend.modules.transaction.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.UUID;

/** One row per user per transaction. Written once, never updated. */
@Entity
@Immutable
@Table(name = "transaction_participants")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TransactionParticipant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "transaction_id", nullable = false, updatable = false)
    private UUID transactionId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, updatable = false, length = 6)
    private ParticipantDirection direction;

    @Column(name = "counterparty_user_id", updatable = false)
    private UUID counterpartyUserId;

    // Copied from the transaction's createdAt, so history order matches the transaction.
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static TransactionParticipant of(UUID transactionId, UUID userId, ParticipantDirection direction,
                                            UUID counterpartyUserId, Instant createdAt) {
        TransactionParticipant participant = new TransactionParticipant();
        participant.transactionId = transactionId;
        participant.userId = userId;
        participant.direction = direction;
        participant.counterpartyUserId = counterpartyUserId;
        participant.createdAt = createdAt;
        return participant;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof TransactionParticipant other)) return false;
        return id != null && id.equals(other.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}