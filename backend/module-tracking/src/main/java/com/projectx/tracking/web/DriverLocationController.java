package com.projectx.tracking.web;

import com.projectx.common.web.ApiResponse;
import com.projectx.tracking.dto.DriverLocationBatch;
import com.projectx.tracking.service.DriverLocationService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The driver app's phone-as-GPS-tracker upload. Only the trip's own driver, only while the trip is underway. */
@RestController
public class DriverLocationController {

    private final DriverLocationService driverLocationService;

    public DriverLocationController(DriverLocationService driverLocationService) {
        this.driverLocationService = driverLocationService;
    }

    @PostMapping("/trips/{tripId}/locations")
    @PreAuthorize("hasRole('DRIVER')")
    public ApiResponse<DriverLocationBatch.Result> record(@PathVariable Long tripId, @Valid @RequestBody DriverLocationBatch batch) {
        return ApiResponse.ok(driverLocationService.record(tripId, batch));
    }
}
