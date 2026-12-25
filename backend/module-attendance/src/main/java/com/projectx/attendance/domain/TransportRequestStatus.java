package com.projectx.attendance.domain;

import java.util.Set;

public enum TransportRequestStatus {
    /** First approval: the platform checks the bus inspection and the driver's papers. */
    PENDING_PLATFORM,
    /** Second approval: the school admin or principal. */
    PENDING_SCHOOL,
    APPROVED,
    REJECTED;

    public static final Set<TransportRequestStatus> OPEN = Set.of(PENDING_PLATFORM, PENDING_SCHOOL);
}
