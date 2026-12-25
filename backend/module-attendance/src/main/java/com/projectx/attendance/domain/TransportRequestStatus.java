package com.projectx.attendance.domain;

import java.util.Set;

public enum TransportRequestStatus {
    /** A parent asked; the school still has to pick a route and stop. */
    NEEDS_ROUTE,
    /** First approval: the platform checks the bus inspection and the driver's papers. */
    PENDING_PLATFORM,
    /** Second approval: the school admin or principal. */
    PENDING_SCHOOL,
    APPROVED,
    REJECTED,
    /** The parent took their own request back. */
    CANCELLED;

    public static final Set<TransportRequestStatus> OPEN = Set.of(NEEDS_ROUTE, PENDING_PLATFORM, PENDING_SCHOOL);
}
