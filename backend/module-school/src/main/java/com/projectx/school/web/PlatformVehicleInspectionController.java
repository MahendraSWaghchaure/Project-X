package com.projectx.school.web;

import com.projectx.common.web.ApiResponse;
import com.projectx.common.web.PageResponse;
import com.projectx.school.dto.VehicleInspectionDtos.RecordInspectionRequest;
import com.projectx.school.dto.VehicleInspectionDtos.VehicleInspectionResponse;
import com.projectx.school.service.VehicleInspectionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/platform-admin/vehicles/{vehicleId}/inspections")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class PlatformVehicleInspectionController {

    private final VehicleInspectionService inspectionService;

    public PlatformVehicleInspectionController(VehicleInspectionService inspectionService) {
        this.inspectionService = inspectionService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<VehicleInspectionResponse> record(@PathVariable Long vehicleId,
                                                         @Valid @RequestBody RecordInspectionRequest request) {
        return ApiResponse.ok(inspectionService.record(vehicleId, request));
    }

    @GetMapping
    public ApiResponse<PageResponse<VehicleInspectionResponse>> history(@PathVariable Long vehicleId,
                                                                        @RequestParam(required = false) Integer page,
                                                                        @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(inspectionService.history(vehicleId, page, size));
    }
}
