package com.projectx.tracking.dto;

import com.projectx.tracking.domain.TripDirection;
import java.time.Instant;
import java.time.LocalTime;

/**
 * A parent's "when does the bus reach my child's stop" answer. Only {@code status} is always set; the trip and
 * stop fields are filled once they are known, and minutes/stopsAway/distanceMeters only while EN_ROUTE.
 */
public record RideEtaResponse(
        RideEtaStatus status,
        Long tripId,
        TripDirection direction,
        Long routeStopId,
        String stopLabel,
        LocalTime scheduledTime,
        Integer minutes,
        Integer stopsAway,
        Integer distanceMeters,
        Instant locationRecordedAt) {

    public enum RideEtaStatus {
        /** The child has no route/stop assigned yet. */
        NO_ROUTE,
        /** The child's route has no trip running right now. */
        NO_ACTIVE_TRIP,
        /** A trip is running but the vehicle hasn't reported a position yet. */
        NO_LOCATION,
        /** The vehicle is on its way to the child's stop. */
        EN_ROUTE,
        /** The vehicle has already reached the child's stop on this trip. */
        ARRIVED
    }

    public static RideEtaResponse of(RideEtaStatus status) {
        return new RideEtaResponse(status, null, null, null, null, null, null, null, null, null);
    }
}
