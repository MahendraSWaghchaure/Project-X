package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.common.web.ApiResponse;
import com.projectx.common.web.PageResponse;
import com.projectx.notification.domain.NotificationChannel;
import com.projectx.notification.domain.NotificationRecord;
import com.projectx.notification.domain.NotificationStatus;
import com.projectx.notification.dto.NotificationRecordResponse;
import com.projectx.notification.repo.NotificationRecordRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class NotificationCategoryFilterTest extends SchoolAttendanceTestKit {

    @Autowired
    NotificationRecordRepository notificationRecordRepository;

    @Test
    void filtersTheCallersOwnFeedByCategoryWithCorrectTotals() {
        String adminEmail = unique("notifadmin") + "@test.example";
        Long schoolId = createSchool(platformAdminToken(), adminEmail);
        String adminToken = login(adminEmail, "Sunju#Test2026");
        String parent = newParent(schoolId, adminToken);
        String otherParent = newParent(schoolId, adminToken);
        for (String key : List.of("trip.BOARDED", "geofence.ARRIVED_STOP", "sos.raised", "arrival.SCHOOL_CONFIRMED")) {
            save(subjectOf(parent), key);
        }
        save(subjectOf(otherParent), "arrival.ALERT");

        assertThat(keys(feed("", parent))).containsExactly("arrival.SCHOOL_CONFIRMED", "sos.raised", "geofence.ARRIVED_STOP", "trip.BOARDED");
        assertThat(keys(feed("?category=BUS", parent))).containsExactly("sos.raised", "geofence.ARRIVED_STOP", "trip.BOARDED");
        assertThat(keys(feed("?category=ATTENDANCE", parent))).containsExactly("arrival.SCHOOL_CONFIRMED");
        assertThat(keys(feed("?category=PAYMENTS", parent))).isEmpty();

        PageResponse<NotificationRecordResponse> firstPage = ok(feed("?category=BUS&size=2", parent));
        assertThat(firstPage.content()).hasSize(2);
        assertThat(firstPage.totalElements()).isEqualTo(3);
        assertThat(ok(feed("?size=5000", parent)).size()).isEqualTo(100);

        assertStatus(feed("?category=NOPE", parent), HttpStatus.BAD_REQUEST);
        assertStatus(feed("?category=BUS", null), HttpStatus.UNAUTHORIZED);
    }

    private void save(Long userId, String templateKey) {
        notificationRecordRepository.save(new NotificationRecord(userId, NotificationChannel.PUSH, templateKey, "body",
                NotificationStatus.SENT, null));
    }

    private List<String> keys(ResponseEntity<ApiResponse<PageResponse<NotificationRecordResponse>>> response) {
        return ok(response).content().stream().map(NotificationRecordResponse::templateKey).toList();
    }

    private ResponseEntity<ApiResponse<PageResponse<NotificationRecordResponse>>> feed(String query, String token) {
        return exchange("/notifications/me" + query, HttpMethod.GET, null, token, new ParameterizedTypeReference<>() {});
    }
}
