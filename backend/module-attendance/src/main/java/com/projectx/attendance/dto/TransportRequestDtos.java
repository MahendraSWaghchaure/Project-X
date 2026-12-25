package com.projectx.attendance.dto;

import com.projectx.attendance.domain.TransportBlocker;
import com.projectx.attendance.domain.TransportRequestSource;
import com.projectx.attendance.domain.TransportRequestStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class TransportRequestDtos {

    private TransportRequestDtos() {
    }

    /** {@code guardianEmail} may be left out when the student's record already has one. */
    public record CreateTransportRequest(@NotNull Long studentId, @NotNull Long routeId, @NotNull Long routeStopId,
                                         @Email @Size(max = 255) String guardianEmail) {
    }

    public record ChooseRouteRequest(@NotNull Long routeId, @NotNull Long routeStopId) {
    }

    public record RejectTransportRequest(@NotBlank @Size(max = 500) String reason) {
    }

    /**
     * {@code blockers} is worked out live for a request with a route (empty = nothing in the way) and is always empty for a
     * decided one. The home address and position are only filled in for the school, which needs them to pick a stop.
     */
    public record TransportRequestResponse(
            Long id, TransportRequestStatus status, Long schoolId, String schoolName,
            Long studentId, String studentName, String classroomName, String guardianName, String guardianEmail,
            Long routeId, String routeName, String stopName,
            Long vehicleId, String vehicleRegistrationNumber, LocalDate inspectionValidUntil,
            Long driverId, String driverName, LocalDate driverLicenseExpiry,
            List<TransportBlocker> blockers, String rejectionReason,
            Instant createdAt, Instant platformDecidedAt, Instant schoolDecidedAt,
            TransportRequestSource source, String parentNote, String homeAddress, Double homeLatitude, Double homeLongitude) {
    }

    /** What the parent sees of their own request - no staff, bus or driver details before it is approved. */
    public record MyTransportRequestResponse(Long id, TransportRequestStatus status, String studentName, String schoolName,
                                             String rejectionReason, Instant createdAt) {
    }

    /** {@code inviteToken} is present when the parent still has to set a password; shown once so the school can share the link. */
    public record TransportApprovalResponse(TransportRequestResponse request, Long childId, String inviteToken) {
    }
}
