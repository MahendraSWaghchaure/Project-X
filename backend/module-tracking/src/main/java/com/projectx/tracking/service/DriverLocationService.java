package com.projectx.tracking.service;

import com.projectx.common.exception.ForbiddenOperationException;
import com.projectx.common.exception.ResourceNotFoundException;
import com.projectx.school.domain.Vehicle;
import com.projectx.school.repo.VehicleRepository;
import com.projectx.tracking.domain.Trip;
import com.projectx.tracking.domain.TripStatus;
import com.projectx.tracking.dto.DriverLocationBatch;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Accepts GPS fixes from the assigned driver's phone for a trip that is underway and feeds them
 * into the same pipeline as hardware trackers ({@link LocationIngestService}), so the live map,
 * geofence alerts and arrival detection work identically whichever source a bus uses.
 */
@Service
@Transactional
public class DriverLocationService {

    /** Phone fixes worse than this are noise (indoor / cell-tower fallback) and would make the bus jump around the map. */
    static final double MAX_ACCURACY_METERS = 150;
    /** Buffered offline fixes older than this are history, not "live" - dropped rather than replayed into geofencing. */
    static final Duration MAX_AGE = Duration.ofMinutes(15);
    private static final Duration CLOCK_SKEW = Duration.ofMinutes(2);

    private final TripService tripService;
    private final VehicleRepository vehicleRepository;
    private final LocationIngestService locationIngestService;

    public DriverLocationService(TripService tripService, VehicleRepository vehicleRepository,
                                 LocationIngestService locationIngestService) {
        this.tripService = tripService;
        this.vehicleRepository = vehicleRepository;
        this.locationIngestService = locationIngestService;
    }

    public DriverLocationBatch.Result record(Long tripId, DriverLocationBatch batch) {
        Trip trip = tripService.findAndAuthorizeAsDriverOrSchoolAdmin(tripId);
        if (trip.getStatus() != TripStatus.IN_PROGRESS && trip.getStatus() != TripStatus.DELAYED) {
            throw new ForbiddenOperationException("Trip is not in progress - start the trip before sharing location");
        }
        Vehicle vehicle = vehicleRepository.findById(trip.getVehicleId())
                .orElseThrow(() -> ResourceNotFoundException.of("Vehicle", trip.getVehicleId()));

        Instant now = Instant.now();
        List<DriverLocationBatch.Point> usable = batch.points().stream()
                .map(p -> p.recordedAt() == null ? withTime(p, now) : p)
                .filter(p -> p.accuracyMeters() == null || p.accuracyMeters() <= MAX_ACCURACY_METERS)
                .filter(p -> !p.recordedAt().isAfter(now.plus(CLOCK_SKEW)))
                .filter(p -> !p.recordedAt().isBefore(now.minus(MAX_AGE)))
                // Oldest first, so speed/stop detection sees them in the order they happened.
                .sorted(Comparator.comparing(DriverLocationBatch.Point::recordedAt))
                .toList();
        for (DriverLocationBatch.Point p : usable) {
            locationIngestService.recordPing(vehicle, p.latitude(), p.longitude(), p.speedKmh(), p.headingDegrees(), p.recordedAt());
        }
        return new DriverLocationBatch.Result(usable.size(), batch.points().size() - usable.size());
    }

    private static DriverLocationBatch.Point withTime(DriverLocationBatch.Point p, Instant at) {
        return new DriverLocationBatch.Point(p.latitude(), p.longitude(), p.speedKmh(), p.headingDegrees(), p.accuracyMeters(), at);
    }
}
