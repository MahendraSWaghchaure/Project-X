package com.projectx.common.geo;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.io.Serializable;

/**
 * Plain lat/lng DTO used at the API boundary; entities persist {@link org.locationtech.jts.geom.Point} instead.
 * Serializable because it is stored in the Redis-backed geofence lookup cache (GeoLookupCacheService).
 */
public record GeoPoint(
        @DecimalMin("-90.0") @DecimalMax("90.0") double latitude,
        @DecimalMin("-180.0") @DecimalMax("180.0") double longitude) implements Serializable {
}
