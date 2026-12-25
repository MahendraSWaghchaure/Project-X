package com.projectx.attendance.domain;

/** Why a route cannot take a new child yet. Sent to the client as codes, which it translates. */
public enum TransportBlocker {
    ROUTE_INACTIVE,
    NO_VEHICLE,
    VEHICLE_NOT_ACTIVE,
    VEHICLE_NOT_INSPECTED,
    VEHICLE_FAILED_INSPECTION,
    VEHICLE_INSPECTION_EXPIRED,
    NO_DRIVER,
    DRIVER_NOT_WORKING,
    DRIVER_NOT_VERIFIED,
    DRIVER_LICENSE_EXPIRED
}
