package com.projectx.notification.web;

import com.projectx.common.security.CurrentUserContext;
import com.projectx.common.web.ApiResponse;
import com.projectx.common.web.PageResponse;
import com.projectx.notification.domain.NotificationCategory;
import com.projectx.notification.dto.NotificationRecordResponse;
import com.projectx.notification.dto.RegisterDeviceTokenRequest;
import com.projectx.notification.service.DeviceTokenService;
import com.projectx.notification.service.NotificationFeedService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class NotificationController {

    private final NotificationFeedService notificationFeedService;
    private final DeviceTokenService deviceTokenService;

    public NotificationController(NotificationFeedService notificationFeedService, DeviceTokenService deviceTokenService) {
        this.notificationFeedService = notificationFeedService;
        this.deviceTokenService = deviceTokenService;
    }

    @GetMapping("/notifications/me")
    public ApiResponse<PageResponse<NotificationRecordResponse>> myNotifications(
            @RequestParam(required = false) NotificationCategory category, @PageableDefault(size = 30) Pageable pageable) {
        return ApiResponse.ok(notificationFeedService.listMine(category, pageable));
    }

    /** Lets the frontend register/refresh the current user's FCM device token - backend-only wiring; see FirebasePushSender. */
    @PostMapping("/notifications/me/device-token")
    public ApiResponse<Void> registerDeviceToken(@Valid @RequestBody RegisterDeviceTokenRequest request) {
        deviceTokenService.register(CurrentUserContext.get().userId(), request.token());
        return ApiResponse.ok(null);
    }
}
