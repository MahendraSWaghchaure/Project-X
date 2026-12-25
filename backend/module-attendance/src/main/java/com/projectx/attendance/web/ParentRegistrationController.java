package com.projectx.attendance.web;

import com.projectx.attendance.dto.ParentRegistrationDtos.CompleteRegistrationRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.HelpReceipt;
import com.projectx.attendance.dto.ParentRegistrationDtos.HelpRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.HelpRequestResponse;
import com.projectx.attendance.dto.ParentRegistrationDtos.StartRegistrationRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.StartRegistrationResponse;
import com.projectx.attendance.dto.ParentRegistrationDtos.VerifyCodeRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.VerifyCodeResponse;
import com.projectx.attendance.service.ParentHelpService;
import com.projectx.attendance.service.ParentRegistrationService;
import com.projectx.common.web.ApiResponse;
import com.projectx.common.web.PageResponse;
import com.projectx.identity.dto.TokenResponse;
import jakarta.validation.Valid;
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
 * {@code /public/parent-registrations/**} is unauthenticated and rate limited (RateLimitFilter). The session token travels in
 * the body, not the path, so it does not end up in access logs. The school's own endpoints are SCHOOL_ADMIN only.
 */
@RestController
public class ParentRegistrationController {

    private final ParentRegistrationService registrationService;
    private final ParentHelpService helpService;

    public ParentRegistrationController(ParentRegistrationService registrationService, ParentHelpService helpService) {
        this.registrationService = registrationService;
        this.helpService = helpService;
    }

    @PostMapping("/public/parent-registrations")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<StartRegistrationResponse> start(@Valid @RequestBody StartRegistrationRequest request) {
        return ApiResponse.ok(registrationService.start(request));
    }

    @PostMapping("/public/parent-registrations/verify")
    public ApiResponse<VerifyCodeResponse> verify(@Valid @RequestBody VerifyCodeRequest request) {
        return ApiResponse.ok(registrationService.verify(request));
    }

    @PostMapping("/public/parent-registrations/complete")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TokenResponse> complete(@Valid @RequestBody CompleteRegistrationRequest request) {
        return ApiResponse.ok(registrationService.complete(request));
    }

    @PostMapping("/public/parent-registrations/help")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<HelpReceipt> askForHelp(@Valid @RequestBody HelpRequest request) {
        return ApiResponse.ok(helpService.submit(request));
    }

    @GetMapping("/schools/{schoolId}/parent-help-requests")
    @PreAuthorize("hasRole('SCHOOL_ADMIN')")
    public ApiResponse<PageResponse<HelpRequestResponse>> listHelpRequests(
            @PathVariable Long schoolId, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(helpService.listWaiting(schoolId, page, size));
    }

    @PostMapping("/schools/{schoolId}/parent-help-requests/{requestId}/handled")
    @PreAuthorize("hasRole('SCHOOL_ADMIN')")
    public ApiResponse<HelpRequestResponse> markHandled(@PathVariable Long schoolId, @PathVariable Long requestId) {
        return ApiResponse.ok(helpService.markHandled(schoolId, requestId));
    }
}
