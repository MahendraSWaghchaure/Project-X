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
 * REJECTED on the way; one from a parent starts at NEEDS_ROUTE, because the school picks the route; {@code version} makes two people deciding at once a 409 for the second one.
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

    /** Null while a parent's request waits for the school to pick a route. */
    @Column(name = "route_id")
    private Long routeId;

    /** Null only if the stop was deleted from the route after the request was made. */
    @Column(name = "route_stop_id")
    private Long routeStopId;

    @Column(name = "guardian_email", nullable = false)
    private String guardianEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private TransportRequestStatus status = TransportRequestStatus.PENDING_PLATFORM;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TransportRequestSource source = TransportRequestSource.SCHOOL;

    @Column(name = "parent_note", length = 300)
    private String parentNote;

    /** When the parent agreed to the child's ride and location details being used; null for requests made by the school. */
    @Column(name = "guardian_consent_at")
    private Instant guardianConsentAt;

    @Column(name = "route_chosen_by_user_id")
    private Long routeChosenByUserId;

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
        this.routeChosenByUserId = requestedByUserId;
    }

    /** Only call this once the parent has agreed; the time is kept as the record of it. */
    public static TransportRequest fromParent(Long schoolId, Long studentId, Long parentUserId, String email, String note) {
        TransportRequest request = new TransportRequest();
        request.schoolId = schoolId;
        request.studentId = studentId;
        request.requestedByUserId = parentUserId;
        request.guardianEmail = email;
        request.parentNote = note;
        request.source = TransportRequestSource.PARENT;
        request.status = TransportRequestStatus.NEEDS_ROUTE;
        request.guardianConsentAt = Instant.now();
        return request;
    }

    public void chooseRoute(Long userId, Long routeId, Long routeStopId) {
        if (status != TransportRequestStatus.NEEDS_ROUTE) {
            throw new ConflictException("This request already has a route");
        }
        this.routeId = routeId;
        this.routeStopId = routeStopId;
        routeChosenByUserId = userId;
        rejectionReason = null;
        status = TransportRequestStatus.PENDING_PLATFORM;
    }

    public void cancelAsParent() {
        requireOpen();
        status = TransportRequestStatus.CANCELLED;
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

    /** The platform's no is about the bus or driver, so a parent's request goes back to the school to pick another route. */
    public void rejectAsPlatform(Long userId, String reason) {
        requireStatus(TransportRequestStatus.PENDING_PLATFORM);
        if (source == TransportRequestSource.PARENT) {
            status = TransportRequestStatus.NEEDS_ROUTE;
            routeId = null;
            routeStopId = null;
        } else {
            status = TransportRequestStatus.REJECTED;
        }
        platformDecidedByUserId = userId;
        platformDecidedAt = Instant.now();
        rejectionReason = reason;
    }

    /** The school may withdraw at either step - it does not have to wait for the platform to say no. */
    public void rejectAsSchool(Long userId, String reason) {
        requireOpen();
        status = TransportRequestStatus.REJECTED;
        schoolDecidedByUserId = userId;
        schoolDecidedAt = Instant.now();
        rejectionReason = reason;
    }

    private void requireOpen() {
        if (!TransportRequestStatus.OPEN.contains(status)) {
            throw alreadyDecided();
        }
    }

    private void requireStatus(TransportRequestStatus expected) {
        if (status == expected) {
            return;
        }
        if (status == TransportRequestStatus.NEEDS_ROUTE) {
            throw new ConflictException("The school has to choose a route first");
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

    public boolean isFromParent() {
        return source == TransportRequestSource.PARENT;
    }

    public TransportRequestSource getSource() {
        return source;
    }

    public String getParentNote() {
        return parentNote;
    }

    /** The person at the school who picked the route, so the one to tell about the platform's decision. */
    public Long getRouteChosenByUserId() {
        return routeChosenByUserId;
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
