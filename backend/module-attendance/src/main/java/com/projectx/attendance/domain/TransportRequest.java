package com.projectx.attendance.domain;

import com.projectx.common.domain.Auditable;
import com.projectx.common.exception.ConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

/**
 * A student already on the register asking for the school bus. Moves PENDING_PLATFORM -> PENDING_SCHOOL -> APPROVED, or to
 * REJECTED from either pending step; {@code version} makes two people deciding at once a 409 for the second one.
 */
@Entity
@Table(name = "transport_requests")
public class TransportRequest extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(name = "route_id", nullable = false)
    private Long routeId;

    /** Null only if the stop was deleted from the route after the request was made. */
    @Column(name = "route_stop_id")
    private Long routeStopId;

    @Column(name = "guardian_email", nullable = false)
    private String guardianEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private TransportRequestStatus status = TransportRequestStatus.PENDING_PLATFORM;

    @Column(name = "requested_by_user_id", nullable = false)
    private Long requestedByUserId;

    @Column(name = "platform_decided_by_user_id")
    private Long platformDecidedByUserId;

    @Column(name = "platform_decided_at")
    private Instant platformDecidedAt;

    @Column(name = "school_decided_by_user_id")
    private Long schoolDecidedByUserId;

    @Column(name = "school_decided_at")
    private Instant schoolDecidedAt;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    protected TransportRequest() {
    }

    public TransportRequest(Long schoolId, Long studentId, Long routeId, Long routeStopId, String guardianEmail,
                            Long requestedByUserId) {
        this.schoolId = schoolId;
        this.studentId = studentId;
        this.routeId = routeId;
        this.routeStopId = routeStopId;
        this.guardianEmail = guardianEmail;
        this.requestedByUserId = requestedByUserId;
    }

    public void approveAsPlatform(Long userId) {
        requireStatus(TransportRequestStatus.PENDING_PLATFORM);
        status = TransportRequestStatus.PENDING_SCHOOL;
        platformDecidedByUserId = userId;
        platformDecidedAt = Instant.now();
    }

    public void approveAsSchool(Long userId) {
        requireStatus(TransportRequestStatus.PENDING_SCHOOL);
        status = TransportRequestStatus.APPROVED;
        schoolDecidedByUserId = userId;
        schoolDecidedAt = Instant.now();
    }

    public void rejectAsPlatform(Long userId, String reason) {
        requireStatus(TransportRequestStatus.PENDING_PLATFORM);
        status = TransportRequestStatus.REJECTED;
        platformDecidedByUserId = userId;
        platformDecidedAt = Instant.now();
        rejectionReason = reason;
    }

    /** The school may withdraw at either step - it does not have to wait for the platform to say no. */
    public void rejectAsSchool(Long userId, String reason) {
        if (!TransportRequestStatus.OPEN.contains(status)) {
            throw alreadyDecided();
        }
        status = TransportRequestStatus.REJECTED;
        schoolDecidedByUserId = userId;
        schoolDecidedAt = Instant.now();
        rejectionReason = reason;
    }

    private void requireStatus(TransportRequestStatus expected) {
        if (status == expected) {
            return;
        }
        if (status == TransportRequestStatus.PENDING_PLATFORM) {
            throw new ConflictException("Sunju has to approve the bus and driver first");
        }
        throw alreadyDecided();
    }

    private static ConflictException alreadyDecided() {
        return new ConflictException("This request has already been decided");
    }

    public Long getId() {
        return id;
    }

    public Long getSchoolId() {
        return schoolId;
    }

    public Long getStudentId() {
        return studentId;
    }

    public Long getRouteId() {
        return routeId;
    }

    public Long getRouteStopId() {
        return routeStopId;
    }

    public String getGuardianEmail() {
        return guardianEmail;
    }

    public TransportRequestStatus getStatus() {
        return status;
    }

    public Long getRequestedByUserId() {
        return requestedByUserId;
    }

    public Instant getPlatformDecidedAt() {
        return platformDecidedAt;
    }

    public Instant getSchoolDecidedAt() {
        return schoolDecidedAt;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }
}
