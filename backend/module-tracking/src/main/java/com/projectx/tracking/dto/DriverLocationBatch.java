package com.projectx.tracking.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * Positions from the driver's phone, which acts as the bus's GPS tracker when the vehicle has no
 * hardware device. A batch because the phone buffers fixes while offline (or while Android delays
 * background work) and uploads them together when it can.
 */
public record DriverLocationBatch(@NotEmpty @Size(max = 50) List<@Valid @NotNull Point> points) {

    public record Point(
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude,
            @DecimalMin("0") @DecimalMax("300") Double speedKmh,
            @DecimalMin("0") @DecimalMax("360") Double headingDegrees,
            @DecimalMin("0") Double accuracyMeters,
            Instant recordedAt) {
    }

    /** How many points were stored vs dropped (too inaccurate, too old, or from the future). */
    public record Result(int accepted, int dropped) {
    }
}
