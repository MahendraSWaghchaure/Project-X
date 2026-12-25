package com.projectx.attendance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * One attempt by a parent to prove a phone number is theirs. Only hashes of the session token and the code are stored.
 * {@code codeHash} is null when the number matched nobody: such a row counts attempts and expires like any other, but no
 * code can ever satisfy it. State changes go through the conditional updates in ParentRegistrationRepository.
 */
@Entity
@Table(name = "parent_registrations")
public class ParentRegistration {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    /** Canonical digits, see PhoneNumbers. */
    @Column(nullable = false, length = 32)
    private String phone;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "code_hash", length = 64)
    private String codeHash;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected ParentRegistration() {
    }

    public ParentRegistration(Long schoolId, String phone, String tokenHash, String codeHash, Instant expiresAt) {
        this.schoolId = schoolId;
        this.phone = phone;
        this.tokenHash = tokenHash;
        this.codeHash = codeHash;
        this.expiresAt = expiresAt;
    }

    public Long getId() {
        return id;
    }

    public Long getSchoolId() {
        return schoolId;
    }

    public String getPhone() {
        return phone;
    }

    public String getCodeHash() {
        return codeHash;
    }
}
