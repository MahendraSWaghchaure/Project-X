package com.projectx.school.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Configures which band of distance-from-school this route auto-allocates children from - see
 * Route.coversDistance. autoAssignEnabled null keeps the stored value; pass false to take this
 * route out of auto-assign matching entirely regardless of its zone bounds.
 */
public record UpdateRouteZoneRequest(@NotNull @Min(0) Integer zoneMinRadiusMeters, Integer zoneMaxRadiusMeters,
        Boolean autoAssignEnabled) {
}
