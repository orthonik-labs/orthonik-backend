package com.orthonik.backend.modules.identity.repository;

import com.orthonik.backend.modules.identity.entity.RefreshToken;
import com.orthonik.backend.modules.identity.entity.RefreshTokenStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Same lookup, but locks the row (SELECT ... FOR UPDATE) until the transaction ends.
     * Two simultaneous refreshes with the same token are therefore handled one after the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshToken t where t.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.status = :newStatus "
            + "where t.familyId = :familyId and t.status <> :newStatus")
    int updateStatusByFamilyId(@Param("familyId") UUID familyId,
                               @Param("newStatus") RefreshTokenStatus newStatus);

    /** Cancels every token of one login session. Returns how many rows changed. */
    default int revokeFamily(UUID familyId) {
        return updateStatusByFamilyId(familyId, RefreshTokenStatus.REVOKED);
    }
}