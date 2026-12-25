package com.projectx.attendance.repo;

import com.projectx.attendance.domain.ParentRegistration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ParentRegistrationRepository extends JpaRepository<ParentRegistration, Long> {

    Optional<ParentRegistration> findByTokenHash(String tokenHash);

    long countByPhoneAndCreatedAtAfter(String phone, Instant since);

    /** Spends one guess. Returns 0 when the code has expired, was already used, or has no guesses left. */
    @Modifying
    @Query("update ParentRegistration r set r.attempts = r.attempts + 1 "
            + "where r.tokenHash = :hash and r.verifiedAt is null and r.attempts < :maxAttempts and r.expiresAt > :now")
    int spendAttempt(@Param("hash") String hash, @Param("maxAttempts") int maxAttempts, @Param("now") Instant now);

    @Modifying
    @Query("update ParentRegistration r set r.verifiedAt = :now, r.expiresAt = :expiresAt where r.id = :id and r.verifiedAt is null")
    int markVerified(@Param("id") Long id, @Param("now") Instant now, @Param("expiresAt") Instant expiresAt);

    /** Single use: exactly one caller gets 1 for a verified session, even when two submit at once. */
    @Modifying
    @Query("update ParentRegistration r set r.completedAt = :now "
            + "where r.tokenHash = :hash and r.verifiedAt is not null and r.completedAt is null and r.expiresAt > :now")
    int markCompleted(@Param("hash") String hash, @Param("now") Instant now);

    @Modifying
    @Query("delete from ParentRegistration r where r.createdAt < :before")
    int deleteCreatedBefore(@Param("before") Instant before);
}
