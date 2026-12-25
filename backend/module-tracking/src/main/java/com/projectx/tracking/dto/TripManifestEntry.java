package com.projectx.tracking.dto;

import java.time.LocalTime;

/**
 * One child on the driver's trip list. The stop fields are null for a child on the route without a stop assigned;
 * stopReached is true once the vehicle has reached that stop on this trip (any child's ARRIVED_STOP event).
 */
public record TripManifestEntry(
        Long childId, String firstName, String lastName, boolean absentToday,
        Long routeStopId, String stopLabel, Integer stopSequence, LocalTime stopScheduledTime, boolean stopReached) {
}
