package com.projectx.tracking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.projectx.common.geo.GeoPoints;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Point;

class RideEtaCalculatorTest {

    private final RideEtaProperties properties = new RideEtaProperties();

    // About 1.11 km apart along a meridian (0.01 degrees of latitude).
    private final Point bus = GeoPoints.toPoint(18.50, 73.86);
    private final Point stopA = GeoPoints.toPoint(18.51, 73.86);
    private final Point stopB = GeoPoints.toPoint(18.52, 73.86);

    @Test
    void directStopUsesRoadFactorAndReportedSpeed() {
        // 1112 m * 1.3 = 1445 m at 30 km/h = 173 s -> rounds up to 3 minutes, no stops before.
        var estimate = RideEtaCalculator.estimate(bus, List.of(stopA), 30.0, properties);
        assertThat(estimate.stopsAway()).isZero();
        assertThat(estimate.distanceMeters()).isBetween(1440, 1450);
        assertThat(estimate.minutes()).isEqualTo(3);
    }

    @Test
    void crawlingOrMissingSpeedFallsBackToDefault() {
        // 1445 m at the 20 km/h default = 260 s -> 5 minutes, whether speed is null or below the usable minimum.
        assertThat(RideEtaCalculator.estimate(bus, List.of(stopA), null, properties).minutes()).isEqualTo(5);
        assertThat(RideEtaCalculator.estimate(bus, List.of(stopA), 3.0, properties).minutes()).isEqualTo(5);
    }

    @Test
    void earlierStopsAddDistanceAndDwellTime() {
        // 2224 m * 1.3 = 2891 m at 20 km/h = 520 s, plus 60 s dwell at stop A = 580 s -> 10 minutes.
        var estimate = RideEtaCalculator.estimate(bus, List.of(stopA, stopB), 20.0, properties);
        assertThat(estimate.stopsAway()).isEqualTo(1);
        assertThat(estimate.minutes()).isEqualTo(10);
    }

    @Test
    void busAtTheStopStillShowsAtLeastOneMinute() {
        assertThat(RideEtaCalculator.estimate(stopA, List.of(stopA), 25.0, properties).minutes()).isEqualTo(1);
    }

    @Test
    void anEmptyPathIsAProgrammingError() {
        assertThatThrownBy(() -> RideEtaCalculator.estimate(bus, List.of(), 20.0, properties))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
