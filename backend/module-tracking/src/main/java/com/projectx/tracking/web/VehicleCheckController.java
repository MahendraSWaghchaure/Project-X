package com.projectx.tracking.web;

import com.projectx.common.web.ApiResponse;
import com.projectx.common.web.PageResponse;
import com.projectx.tracking.dto.SubmitVehicleCheckRequest;
import com.projectx.tracking.dto.VehicleCheckResponse;
import com.projectx.tracking.service.VehicleCheckService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class VehicleCheckController {

    private final VehicleCheckService vehicleCheckService;

    public VehicleCheckController(VehicleCheckService vehicleCheckService) {
        this.vehicleCheckService = vehicleCheckService;
    }

    /** Records (or redoes) today's check for the trip's vehicle. PUT because a second submission replaces the first. */
    @PutMapping("/trips/{tripId}/vehicle-check")
    @PreAuthorize("hasRole('DRIVER')")
    public ApiResponse<VehicleCheckResponse> submit(@PathVariable Long tripId,
                                                    @Valid @RequestBody SubmitVehicleCheckRequest request) {
        return ApiResponse.ok(vehicleCheckService.submit(tripId, request));
    }

    /** Today's check for the trip's vehicle; data is null when it hasn't been done. */
    @GetMapping("/trips/{tripId}/vehicle-check")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'SCHOOL_ADMIN', 'DRIVER')")
    public ApiResponse<VehicleCheckResponse> today(@PathVariable Long tripId) {
        return ApiResponse.ok(vehicleCheckService.todayForTrip(tripId));
    }

    @GetMapping("/schools/{schoolId}/vehicle-checks")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'SCHOOL_ADMIN')")
    public ApiResponse<PageResponse<VehicleCheckResponse>> listForSchool(
            @PathVariable Long schoolId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(vehicleCheckService.listForSchool(schoolId, date, page, size));
    }
}
