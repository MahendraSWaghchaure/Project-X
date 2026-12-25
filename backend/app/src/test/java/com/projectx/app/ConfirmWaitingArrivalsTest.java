package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.attendance.domain.ArrivalKind;
import com.projectx.attendance.domain.AttendanceStatus;
import com.projectx.attendance.domain.SchoolConfirm;
import com.projectx.attendance.dto.AttendanceDtos.ConfirmWaitingResult;
import com.projectx.attendance.dto.StudentDtos.StudentResponse;
import com.projectx.attendance.service.SchoolTime;
import com.projectx.common.events.ChildTripEventType;
import com.projectx.common.web.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class ConfirmWaitingArrivalsTest extends SchoolAttendanceTestKit {

    @Test
    void marksOnlyUnmarkedDroppedStudentsPresentAndIsAdminOnly() {
        Env env = buildEnv();
        Long childA = env.childIds().get(0);
        Long childB = env.childIds().get(1);
        subscribed(env, "WaitA", childA);
        StudentResponse studentB = subscribed(env, "WaitB", childB);
        String path = "/schools/" + env.schoolId() + "/arrivals/confirm-waiting";

        ok(driverEvent(env, childA, ChildTripEventType.DROPPED_AT_SCHOOL));
        ok(driverEvent(env, childB, ChildTripEventType.DROPPED_AT_SCHOOL));
        assertThat(awaitArrival(env, childA, ArrivalKind.SCHOOL_DROP).schoolConfirm()).isEqualTo(SchoolConfirm.PENDING);
        awaitArrival(env, childB, ArrivalKind.SCHOOL_DROP);
        // The teacher already marked B late: confirm-all must leave that mark alone.
        ok(bulk(env, env.teacherToken(), SchoolTime.today(), studentB.id(), AttendanceStatus.LATE));

        // Only admins may confirm in bulk - not the teacher, the driver, a parent, or another school's admin.
        assertStatus(post(path, env.teacherToken()), HttpStatus.FORBIDDEN);
        assertStatus(post(path, env.driverToken()), HttpStatus.FORBIDDEN);
        assertStatus(post(path, env.parentToken()), HttpStatus.FORBIDDEN);
        assertStatus(post(path, null), HttpStatus.UNAUTHORIZED);
        Env otherSchool = buildEnv();
        assertStatus(post(path, otherSchool.adminToken()), HttpStatus.FORBIDDEN);

        ConfirmWaitingResult result = ok(post(path, env.adminToken()));
        assertThat(result.confirmed()).isEqualTo(1);
        assertThat(result.classrooms()).isEqualTo(1);
        assertThat(result.date()).isEqualTo(SchoolTime.today());

        assertThat(awaitSchoolConfirm(env, childA)).isEqualTo(SchoolConfirm.PRESENT);
        assertThat(awaitArrival(env, childB, ArrivalKind.SCHOOL_DROP).schoolConfirm()).isEqualTo(SchoolConfirm.PRESENT);

        // Nothing left waiting: a second press is a no-op.
        assertThat(ok(post(path, env.adminToken())).confirmed()).isZero();
    }

    private ResponseEntity<ApiResponse<ConfirmWaitingResult>> post(String path, String token) {
        return exchange(path, HttpMethod.POST, null, token, new ParameterizedTypeReference<>() {});
    }

    private SchoolConfirm awaitSchoolConfirm(Env env, Long childId) {
        SchoolConfirm confirm = null;
        for (int i = 0; i < 50; i++) {
            confirm = awaitArrival(env, childId, ArrivalKind.SCHOOL_DROP).schoolConfirm();
            if (confirm != SchoolConfirm.PENDING) {
                return confirm;
            }
            sleep(200);
        }
        return confirm;
    }
}
