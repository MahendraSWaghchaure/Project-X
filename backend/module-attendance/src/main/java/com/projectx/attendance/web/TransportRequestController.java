package com.projectx.attendance.web;

import com.projectx.attendance.domain.TransportRequestStatus;
import com.projectx.attendance.dto.TransportRequestDtos.ChooseRouteRequest;
import com.projectx.attendance.dto.TransportRequestDtos.CreateTransportRequest;
import com.projectx.attendance.dto.TransportRequestDtos.MyTransportRequestResponse;
import com.projectx.attendance.dto.TransportRequestDtos.RejectTransportRequest;
import com.projectx.attendance.dto.TransportRequestDtos.TransportApprovalResponse;
import com.projectx.attendance.dto.TransportRequestDtos.TransportRequestResponse;
import com.projectx.attendance.service.TransportRequestService;
import com.projectx.common.web.ApiResponse;
import com.projectx.common.web.PageResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Two approvals by two different parties: the school endpoints are SCHOOL_ADMIN only, so the platform can never give the
 * school's approval for it, and the platform endpoints are PLATFORM_ADMIN only.
 */
@RestController
public class TransportRequestController {

    private static final String SCHOOL = "hasRole('SCHOOL_ADMIN')";
    private static final String PLATFORM = "hasRole('PLATFORM_ADMIN')";
    private static final String PARENT = "hasRole('PARENT')";

    private final TransportRequestService service;

    public TransportRequestController(TransportRequestService service) {
        this.service = service;
    }

    @PostMapping("/schools/{schoolId}/transport-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(SCHOOL)
    public ApiResponse<TransportRequestResponse> create(@PathVariable Long schoolId, @Valid @RequestBody CreateTransportRequest request) {
        return ApiResponse.ok(service.create(schoolId, request));
    }

    @GetMapping("/schools/{schoolId}/transport-requests")
    @PreAuthorize(SCHOOL)
    public ApiResponse<PageResponse<TransportRequestResponse>> listForSchool(
            @PathVariable Long schoolId, @RequestParam(required = false) TransportRequestStatus status,
            @RequestParam(required = false) Long studentId, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(service.listForSchool(schoolId, status, studentId, page, size));
    }

    @PostMapping("/schools/{schoolId}/transport-requests/{requestId}/route")
    @PreAuthorize(SCHOOL)
    public ApiResponse<TransportRequestResponse> chooseRoute(@PathVariable Long schoolId, @PathVariable Long requestId,
                                                             @Valid @RequestBody ChooseRouteRequest request) {
        return ApiResponse.ok(service.chooseRoute(schoolId, requestId, request));
    }

    @GetMapping("/parents/me/transport-requests")
    @PreAuthorize(PARENT)
    public ApiResponse<List<MyTransportRequestResponse>> listMine() {
        return ApiResponse.ok(service.listMine());
    }

    @PostMapping("/parents/me/transport-requests/{requestId}/cancel")
    @PreAuthorize(PARENT)
    public ApiResponse<MyTransportRequestResponse> cancelMine(@PathVariable Long requestId) {
        return ApiResponse.ok(service.cancelMine(requestId));
    }

    @PostMapping("/schools/{schoolId}/transport-requests/{requestId}/approve")
    @PreAuthorize(SCHOOL)
    public ApiResponse<TransportApprovalResponse> approveAsSchool(@PathVariable Long schoolId, @PathVariable Long requestId) {
        return ApiResponse.ok(service.approveAsSchool(schoolId, requestId));
    }

    @PostMapping("/schools/{schoolId}/transport-requests/{requestId}/reject")
    @PreAuthorize(SCHOOL)
    public ApiResponse<TransportRequestResponse> rejectAsSchool(@PathVariable Long schoolId, @PathVariable Long requestId,
                                                                @Valid @RequestBody RejectTransportRequest request) {
        return ApiResponse.ok(service.rejectAsSchool(schoolId, requestId, request.reason()));
    }

    @GetMapping("/platform-admin/transport-requests")
    @PreAuthorize(PLATFORM)
    public ApiResponse<PageResponse<TransportRequestResponse>> listForPlatform(
            @RequestParam(required = false) TransportRequestStatus status, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(service.listForPlatform(status, page, size));
    }

    @PostMapping("/platform-admin/transport-requests/{requestId}/approve")
    @PreAuthorize(PLATFORM)
    public ApiResponse<TransportRequestResponse> approveAsPlatform(@PathVariable Long requestId) {
        return ApiResponse.ok(service.approveAsPlatform(requestId));
    }

    @PostMapping("/platform-admin/transport-requests/{requestId}/reject")
    @PreAuthorize(PLATFORM)
    public ApiResponse<TransportRequestResponse> rejectAsPlatform(@PathVariable Long requestId,
                                                                  @Valid @RequestBody RejectTransportRequest request) {
        return ApiResponse.ok(service.rejectAsPlatform(requestId, request.reason()));
    }
}
