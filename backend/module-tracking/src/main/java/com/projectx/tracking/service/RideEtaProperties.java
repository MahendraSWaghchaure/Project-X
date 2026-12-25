package com.projectx.tracking.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Tuning for the parent-facing "bus arrives in N minutes" estimate. It is a straight-line estimate along the
 * remaining stops (no road-routing service on this single-VM deployment), so these knobs exist to calibrate it
 * against real trips rather than to make it precise.
 */
@ConfigurationProperties(prefix = "projectx.tracking.eta")
public class RideEtaProperties {

    /** Speed assumed when the vehicle reports none, or is crawling/stopped (school-zone city traffic average). */
    private double defaultSpeedKmh = 20.0;

    /** Reported speeds below this are treated as "stopped at a light/stop" and replaced by the default speed. */
    private double minUsableSpeedKmh = 8.0;

    /** Multiplier from straight-line distance to road distance (roads wind; 1.3 is a common urban figure). */
    private double roadFactor = 1.3;

    /** Time added for every stop still to be served before the child's own stop. */
    private int dwellSecondsPerStop = 60;

    public double getDefaultSpeedKmh() {
        return defaultSpeedKmh;
    }

    public void setDefaultSpeedKmh(double defaultSpeedKmh) {
        this.defaultSpeedKmh = defaultSpeedKmh;
    }

    public double getMinUsableSpeedKmh() {
        return minUsableSpeedKmh;
    }

    public void setMinUsableSpeedKmh(double minUsableSpeedKmh) {
        this.minUsableSpeedKmh = minUsableSpeedKmh;
    }

    public double getRoadFactor() {
        return roadFactor;
    }

    public void setRoadFactor(double roadFactor) {
        this.roadFactor = roadFactor;
    }

    public int getDwellSecondsPerStop() {
        return dwellSecondsPerStop;
    }

    public void setDwellSecondsPerStop(int dwellSecondsPerStop) {
        this.dwellSecondsPerStop = dwellSecondsPerStop;
    }
}
