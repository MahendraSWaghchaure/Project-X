package com.projectx.people.web;

import com.projectx.common.web.ApiResponse;
import com.projectx.people.dto.DriverResponse;
import com.projectx.people.dto.UpdateDriverVerificationRequest;
import com.projectx.people.service.DriverService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The platform's document check of any driver, including private ones who do not belong to a school yet. */
@RestController
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class PlatformDriverController {

    private final DriverService driverService;

    public PlatformDriverController(DriverService driverService) {
        this.driverService = driverService;
    }

    @PatchMapping("/platform-admin/drivers/{driverId}/verification")
    public ApiResponse<DriverResponse> verify(@PathVariable Long driverId,
                                              @Valid @RequestBody UpdateDriverVerificationRequest request) {
        return ApiResponse.ok(driverService.verifyAsPlatform(driverId, request.status()));
    }
}
