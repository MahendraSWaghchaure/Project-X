package com.projectx.tracking.service;

import com.projectx.common.geo.GeoPoints;
import java.util.List;
import org.locationtech.jts.geom.Point;

/**
 * Pure arithmetic behind the ride estimate, kept free of repositories so every edge case is unit-testable.
 * The path is the vehicle's position followed by the stops it still has to visit, the child's stop last.
 */
public final class RideEtaCalculator {

    private static final double SECONDS_PER_HOUR = 3600.0;
    private static final double METERS_PER_KM = 1000.0;

    private RideEtaCalculator() {
    }

    public record Estimate(int minutes, int stopsAway, int distanceMeters) {
    }

    /**
     * @param vehicle          current vehicle position
     * @param remainingStops   stops still to be visited in travel order, ending with the child's stop (never empty)
     * @param reportedSpeedKmh the vehicle's last reported speed, may be null
     */
    public static Estimate estimate(Point vehicle, List<Point> remainingStops, Double reportedSpeedKmh,
                                    RideEtaProperties properties) {
        if (remainingStops.isEmpty()) {
            throw new IllegalArgumentException("remainingStops must end with the child's stop");
        }
        double straightLineMeters = 0;
        Point from = vehicle;
        for (Point stop : remainingStops) {
            straightLineMeters += GeoPoints.distanceMeters(from, stop);
            from = stop;
        }
        double roadMeters = straightLineMeters * properties.getRoadFactor();
        double speedKmh = reportedSpeedKmh != null && reportedSpeedKmh >= properties.getMinUsableSpeedKmh()
                ? reportedSpeedKmh
                : properties.getDefaultSpeedKmh();
        int stopsBefore = remainingStops.size() - 1;
        double seconds = roadMeters / METERS_PER_KM / speedKmh * SECONDS_PER_HOUR
                + (double) stopsBefore * properties.getDwellSecondsPerStop();
        int minutes = (int) Math.ceil(seconds / 60.0);
        return new Estimate(Math.max(minutes, 1), stopsBefore, (int) Math.round(roadMeters));
    }
}
