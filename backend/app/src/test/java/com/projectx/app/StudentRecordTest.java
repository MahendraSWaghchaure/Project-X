package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.attendance.domain.AttendanceStatus;
import com.projectx.attendance.dto.AcademicDtos.AssessmentRequest;
import com.projectx.attendance.dto.AcademicDtos.AssessmentResponse;
import com.projectx.attendance.dto.AcademicDtos.AttendanceHistory;
import com.projectx.attendance.dto.AcademicDtos.ChildSchoolRecord;
import com.projectx.attendance.dto.AcademicDtos.CommentRequest;
import com.projectx.attendance.dto.AcademicDtos.CommentResponse;
import com.projectx.attendance.dto.StudentDtos.StudentResponse;
import com.projectx.attendance.service.SchoolTime;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

/** Per-student attendance history (staff) and the parent's read-only school record for their child. */
class StudentRecordTest extends SchoolAttendanceTestKit {

    @Test
    void staffSeeAttendanceHistoryAndParentsSeeOnlySharedComments() {
        Env env = buildEnv();
        Long childId = env.childIds().get(0);
        StudentResponse student = subscribed(env, "Asha", childId);
        StudentResponse other = addStudent(env, "Ravi");
        assertSuccess(bulk(env, env.teacherToken(), SchoolTime.today(),
                student.id(), AttendanceStatus.LATE, other.id(), AttendanceStatus.ABSENT));

        String base = "/schools/" + env.schoolId() + "/students/" + student.id();
        AttendanceHistory history = ok(this.<AttendanceHistory>exchange(base + "/attendance-history", HttpMethod.GET, null,
                env.teacherToken(), new ParameterizedTypeReference<>() {}));
        assertThat(history.late()).isEqualTo(1);
        assertThat(history.absent()).isZero();
        assertThat(history.attendancePercent()).isEqualTo(100.0);
        assertThat(history.days()).hasSize(1);

        assertStatus(this.<AttendanceHistory>exchange(base + "/attendance-history?from=2025-01-01&to=2026-12-31",
                HttpMethod.GET, null, env.adminToken(), new ParameterizedTypeReference<>() {}), HttpStatus.BAD_REQUEST);

        ok(this.<AssessmentResponse>exchange(base + "/assessments", HttpMethod.POST,
                new AssessmentRequest("Unit Test 1", "Maths", new BigDecimal("50"), new BigDecimal("42"), SchoolTime.today()),
                env.teacherToken(), new ParameterizedTypeReference<>() {}));
        ok(this.<CommentResponse>exchange(base + "/comments", HttpMethod.POST,
                new CommentRequest("Great progress in maths", true), env.teacherToken(), new ParameterizedTypeReference<>() {}));
        ok(this.<CommentResponse>exchange(base + "/comments", HttpMethod.POST,
                new CommentRequest("Internal: discuss seating with admin"), env.teacherToken(), new ParameterizedTypeReference<>() {}));

        ChildSchoolRecord record = ok(this.<ChildSchoolRecord>exchange("/parents/me/children/" + childId + "/school-record",
                HttpMethod.GET, null, env.parentToken(), new ParameterizedTypeReference<>() {}));
        assertThat(record.linked()).isTrue();
        assertThat(record.studentName()).isEqualTo("Asha Student");
        assertThat(record.attendance().late()).isEqualTo(1);
        assertThat(record.assessments()).extracting(AssessmentResponse::subject).containsExactly("Maths");
        assertThat(record.comments()).hasSize(1);
        assertThat(record.comments().get(0).text()).isEqualTo("Great progress in maths");

        // A child the school hasn't matched to a student yet is not an error, just "not linked".
        ChildSchoolRecord unlinked = ok(this.<ChildSchoolRecord>exchange(
                "/parents/me/children/" + env.childIds().get(1) + "/school-record", HttpMethod.GET, null, env.parentToken(),
                new ParameterizedTypeReference<>() {}));
        assertThat(unlinked.linked()).isFalse();
        assertThat(unlinked.comments()).isEmpty();
    }

    @Test
    void anotherParentCannotReadTheRecord() {
        Env env = buildEnv();
        Long childId = env.childIds().get(0);
        subscribed(env, "Meera", childId);
        String strangerToken = newParent(env.schoolId(), env.adminToken());
        assertStatus(this.<ChildSchoolRecord>exchange("/parents/me/children/" + childId + "/school-record", HttpMethod.GET,
                null, strangerToken, new ParameterizedTypeReference<>() {}), HttpStatus.NOT_FOUND);
        assertStatus(this.<ChildSchoolRecord>exchange("/parents/me/children/" + childId + "/school-record", HttpMethod.GET,
                null, env.teacherToken(), new ParameterizedTypeReference<>() {}), HttpStatus.FORBIDDEN);
    }
}
