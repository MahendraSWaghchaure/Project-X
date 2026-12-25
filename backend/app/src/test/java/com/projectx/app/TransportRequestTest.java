package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.attendance.domain.TransportBlocker;
import com.projectx.attendance.domain.TransportRequestStatus;
import com.projectx.attendance.dto.StudentDtos.StudentResponse;
import com.projectx.attendance.dto.TransportRequestDtos.CreateTransportRequest;
import com.projectx.attendance.dto.TransportRequestDtos.RejectTransportRequest;
import com.projectx.attendance.dto.TransportRequestDtos.TransportApprovalResponse;
import com.projectx.attendance.dto.TransportRequestDtos.TransportRequestResponse;
import com.projectx.attendance.service.SchoolTime;
import com.projectx.common.web.ApiResponse;
import com.projectx.common.web.PageResponse;
import com.projectx.identity.dto.AcceptInvitationRequest;
import com.projectx.identity.dto.TokenResponse;
import com.projectx.people.domain.DriverVerificationStatus;
import com.projectx.people.dto.ChildResponse;
import com.projectx.people.dto.DriverResponse;
import com.projectx.people.dto.UpdateDriverRequest;
import com.projectx.people.dto.UpdateDriverVerificationRequest;
import com.projectx.school.dto.RouteResponse;
import com.projectx.school.dto.VehicleInspectionDtos.RecordInspectionRequest;
import com.projectx.school.dto.VehicleInspectionDtos.VehicleInspectionResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** A registered student gets the school bus: platform approval (bus + driver papers), then school approval. */
class TransportRequestTest extends SchoolAttendanceTestKit {

    private static final LocalDate TODAY = SchoolTime.today();

    @Test
    void bothApprovalsPutTheStudentOnTheBusWithoutRetypingAnything() {
        Env env = buildEnv();
        RouteResponse route = routeOf(env);
        StudentResponse student = addStudent(env, "Asha");
        String email = unique("asha") + "@test.example";

        TransportRequestResponse request = ok(create(env, env.adminToken(), student.id(), route, email));
        assertThat(request.status()).isEqualTo(TransportRequestStatus.PENDING_PLATFORM);
        assertThat(request.studentName()).isEqualTo("Asha Student");
        assertThat(request.blockers()).containsExactly(TransportBlocker.VEHICLE_NOT_INSPECTED, TransportBlocker.DRIVER_NOT_VERIFIED);

        // The school cannot go first, and the platform cannot approve an unchecked bus or driver.
        assertStatus(approveAsSchool(env, env.adminToken(), request.id()), HttpStatus.CONFLICT);
        String platform = platformAdminToken();
        assertStatus(approveAsPlatform(platform, request.id()), HttpStatus.CONFLICT);
        inspect(platform, route.vehicleId(), true, TODAY.plusMonths(6));
        assertStatus(approveAsPlatform(platform, request.id()), HttpStatus.CONFLICT);
        verifyDriver(platform, route.driverId());

        TransportRequestResponse afterPlatform = ok(approveAsPlatform(platform, request.id()));
        assertThat(afterPlatform.status()).isEqualTo(TransportRequestStatus.PENDING_SCHOOL);
        assertThat(afterPlatform.blockers()).isEmpty();
        assertThat(studentChildId(env, student.id())).isNull();

        TransportApprovalResponse done = ok(approveAsSchool(env, env.adminToken(), request.id()));
        assertThat(done.request().status()).isEqualTo(TransportRequestStatus.APPROVED);
        assertThat(studentChildId(env, student.id())).isEqualTo(done.childId());

        String parentToken = ok(this.<TokenResponse>exchange("/auth/invitations/" + done.inviteToken() + "/accept", HttpMethod.POST,
                new AcceptInvitationRequest("Sunju#Test2026"), null, new ParameterizedTypeReference<>() {})).accessToken();
        ChildResponse child = ok(this.<List<ChildResponse>>exchange("/parents/me/children", HttpMethod.GET, null, parentToken,
                new ParameterizedTypeReference<>() {})).get(0);
        assertThat(child.id()).isEqualTo(done.childId());
        assertThat(child.firstName()).isEqualTo("Asha");
        assertThat(child.routeId()).isEqualTo(route.id());
        assertThat(child.routeStopId()).isEqualTo(route.stops().get(0).id());

        assertStatus(approveAsSchool(env, env.adminToken(), request.id()), HttpStatus.CONFLICT);
        assertStatus(create(env, env.adminToken(), student.id(), route, email), HttpStatus.CONFLICT);

        // A brother or sister joins the same parent account, which already works, so there is no new invite.
        StudentResponse sibling = addStudent(env, "Ravi");
        Long siblingRequest = ok(create(env, env.adminToken(), sibling.id(), route, email.toUpperCase())).id();
        ok(approveAsPlatform(platform, siblingRequest));
        TransportApprovalResponse siblingDone = ok(approveAsSchool(env, env.adminToken(), siblingRequest));
        assertThat(siblingDone.inviteToken()).isNull();
        assertThat(ok(this.<List<ChildResponse>>exchange("/parents/me/children", HttpMethod.GET, null, parentToken,
                new ParameterizedTypeReference<>() {}))).hasSize(2);
    }

    @Test
    void schoolApprovalChecksTheBusAgain() {
        Env env = buildEnv();
        RouteResponse route = routeOf(env);
        String platform = platformAdminToken();
        makeReady(platform, route);
        Long id = ok(create(env, env.adminToken(), addStudent(env, "Late").id(), route, unique("late") + "@test.example")).id();
        ok(approveAsPlatform(platform, id));

        inspect(platform, route.vehicleId(), false, null);
        assertStatus(approveAsSchool(env, env.adminToken(), id), HttpStatus.CONFLICT);
        // The refused approval left nothing behind.
        assertThat(find(env, id).status()).isEqualTo(TransportRequestStatus.PENDING_SCHOOL);
        assertThat(find(env, id).blockers()).containsExactly(TransportBlocker.VEHICLE_FAILED_INSPECTION);

        inspect(platform, route.vehicleId(), true, TODAY);
        ok(approveAsSchool(env, env.adminToken(), id));
    }

    @Test
    void anotherAccountsEmailCannotBeTakenOver() {
        Env env = buildEnv();
        Env other = buildEnv();
        RouteResponse route = routeOf(env);
        String platform = platformAdminToken();
        makeReady(platform, route);
        StudentResponse student = addStudent(env, "Clash");
        String foreignParent = unique("foreign") + "@test.example";
        RouteResponse otherRoute = routeOf(other);
        makeReady(platform, otherRoute);
        Long otherId = ok(create(other, other.adminToken(), addStudent(other, "Theirs").id(), otherRoute, foreignParent)).id();
        ok(approveAsPlatform(platform, otherId));
        ok(approveAsSchool(other, other.adminToken(), otherId));

        for (String email : List.of(PLATFORM_ADMIN_EMAIL, foreignParent)) {
            Long id = ok(create(env, env.adminToken(), student.id(), route, email)).id();
            ok(approveAsPlatform(platform, id));
            assertStatus(approveAsSchool(env, env.adminToken(), id), HttpStatus.CONFLICT);
            ok(rejectAsSchool(env, env.adminToken(), id, "Wrong email"));
        }
        assertThat(studentChildId(env, student.id())).isNull();
    }

    @Test
    void eitherSideCanRejectWithAReasonAndTheSchoolCanAskAgain() {
        Env env = buildEnv();
        RouteResponse route = routeOf(env);
        String platform = platformAdminToken();
        StudentResponse student = addStudent(env, "Retry");
        String email = unique("retry") + "@test.example";

        Long first = ok(create(env, env.adminToken(), student.id(), route, email)).id();
        assertStatus(create(env, env.adminToken(), student.id(), route, email), HttpStatus.CONFLICT);
        assertStatus(rejectAsPlatform(platform, first, " "), HttpStatus.BAD_REQUEST);
        TransportRequestResponse rejected = ok(rejectAsPlatform(platform, first, "Fitness certificate has expired"));
        assertThat(rejected.status()).isEqualTo(TransportRequestStatus.REJECTED);
        assertThat(rejected.rejectionReason()).isEqualTo("Fitness certificate has expired");
        assertStatus(approveAsPlatform(platform, first), HttpStatus.CONFLICT);
        assertStatus(rejectAsSchool(env, env.adminToken(), first, "again"), HttpStatus.CONFLICT);

        Long second = ok(create(env, env.adminToken(), student.id(), route, email)).id();
        ok(rejectAsSchool(env, env.adminToken(), second, "Family moved"));
    }

    @Test
    void badInputIsRefused() {
        Env env = buildEnv();
        Env other = buildEnv();
        RouteResponse route = routeOf(env);
        StudentResponse student = addStudent(env, "Input");
        // The kit's students have no email on record, so leaving it out is an error the school can fix.
        assertStatus(create(env, env.adminToken(), student.id(), route, null), HttpStatus.BAD_REQUEST);
        assertStatus(create(env, env.adminToken(), student.id(), route, "not-an-email"), HttpStatus.BAD_REQUEST);
        // Another school's route or student looks the same as one that does not exist.
        assertStatus(create(env, env.adminToken(), student.id(), routeOf(other), "a@test.example"), HttpStatus.NOT_FOUND);
        assertStatus(create(env, env.adminToken(), addStudent(other, "Theirs").id(), route, "a@test.example"), HttpStatus.NOT_FOUND);
    }

    @Test
    void eachApprovalBelongsToItsOwnSide() {
        Env env = buildEnv();
        Env other = buildEnv();
        RouteResponse route = routeOf(env);
        String platform = platformAdminToken();
        makeReady(platform, route);
        Long id = ok(create(env, env.adminToken(), addStudent(env, "Roles").id(), route, unique("roles") + "@test.example")).id();

        for (String token : List.of(env.adminToken(), env.teacherToken(), env.parentToken(), env.driverToken())) {
            assertStatus(approveAsPlatform(token, id), HttpStatus.FORBIDDEN);
            assertStatus(rejectAsPlatform(token, id, "no"), HttpStatus.FORBIDDEN);
        }
        assertStatus(approveAsPlatform(null, id), HttpStatus.UNAUTHORIZED);
        ok(approveAsPlatform(platform, id));
        for (String token : List.of(platform, env.teacherToken(), env.parentToken(), env.driverToken(), other.adminToken())) {
            assertStatus(approveAsSchool(env, token, id), HttpStatus.FORBIDDEN);
            assertStatus(list(env, token), HttpStatus.FORBIDDEN);
        }
        // Another school using its own path with this id: not found, so nothing is revealed.
        assertStatus(approveAsSchool(other, other.adminToken(), id), HttpStatus.NOT_FOUND);
        assertStatus(rejectAsSchool(other, other.adminToken(), id, "no"), HttpStatus.NOT_FOUND);
    }

    @Test
    void approvingTwiceAtTheSameMomentCreatesOneChild() {
        Env env = buildEnv();
        RouteResponse route = routeOf(env);
        String platform = platformAdminToken();
        makeReady(platform, route);
        Long id = ok(create(env, env.adminToken(), addStudent(env, "Twice").id(), route, unique("twice") + "@test.example")).id();
        ok(approveAsPlatform(platform, id));

        List<HttpStatus> results = Stream.generate(() -> CompletableFuture.supplyAsync(
                        () -> HttpStatus.valueOf(approveAsSchool(env, env.adminToken(), id).getStatusCode().value())))
                .limit(4).toList().stream().map(CompletableFuture::join).toList();
        assertThat(results).containsOnlyOnce(HttpStatus.OK);
        assertThat(results.stream().filter(s -> s != HttpStatus.OK)).containsOnly(HttpStatus.CONFLICT);
    }

    @Test
    void inspectionsArePlatformOnlyAndAPassNeedsPapersAndAValidityDate() {
        Env env = buildEnv();
        Long vehicleId = routeOf(env).vehicleId();
        String platform = platformAdminToken();
        assertStatus(postInspection(env.adminToken(), vehicleId, new RecordInspectionRequest(true, true, TODAY, TODAY.plusDays(1), null)),
                HttpStatus.FORBIDDEN);
        assertStatus(postInspection(platform, Long.MAX_VALUE, new RecordInspectionRequest(true, true, TODAY, TODAY.plusDays(1), null)),
                HttpStatus.NOT_FOUND);
        for (var bad : List.of(
                new RecordInspectionRequest(true, false, TODAY, TODAY.plusDays(1), null),
                new RecordInspectionRequest(true, true, TODAY, null, null),
                new RecordInspectionRequest(true, true, TODAY.minusDays(9), TODAY.minusDays(1), null),
                new RecordInspectionRequest(true, true, TODAY.plusDays(1), TODAY.plusDays(9), null),
                new RecordInspectionRequest(false, true, TODAY, null, " "))) {
            assertStatus(postInspection(platform, vehicleId, bad), HttpStatus.BAD_REQUEST);
        }
        inspect(platform, vehicleId, true, TODAY.plusDays(30));
        inspect(platform, vehicleId, false, null);
        PageResponse<VehicleInspectionResponse> history = ok(this.<PageResponse<VehicleInspectionResponse>>exchange(
                "/platform-admin/vehicles/" + vehicleId + "/inspections", HttpMethod.GET, null, platform, new ParameterizedTypeReference<>() {}));
        assertThat(history.content()).extracting(VehicleInspectionResponse::passed).containsExactly(false, true);
    }

    @Test
    void theSchoolsOwnTickOrANewLicenceDoesNotCountAsPlatformApproval() {
        Env env = buildEnv();
        RouteResponse route = routeOf(env);
        String platform = platformAdminToken();
        inspect(platform, route.vehicleId(), true, TODAY.plusDays(30));
        Long id = ok(create(env, env.adminToken(), addStudent(env, "Tick").id(), route, unique("tick") + "@test.example")).id();

        ok(this.<DriverResponse>exchange("/schools/" + env.schoolId() + "/drivers/" + route.driverId() + "/verification", HttpMethod.PATCH,
                new UpdateDriverVerificationRequest(DriverVerificationStatus.VERIFIED), env.adminToken(), new ParameterizedTypeReference<>() {}));
        assertThat(find(env, id).blockers()).containsExactly(TransportBlocker.DRIVER_NOT_VERIFIED);

        verifyDriver(platform, route.driverId());
        assertThat(find(env, id).blockers()).isEmpty();

        DriverResponse changed = ok(this.<DriverResponse>exchange("/schools/" + env.schoolId() + "/drivers/" + route.driverId(), HttpMethod.PATCH,
                new UpdateDriverRequest("Driver", "Test", "9900000001", unique("NEWLIC"), TODAY.plusYears(1), null, null), env.adminToken(),
                new ParameterizedTypeReference<>() {}));
        assertThat(changed.platformVerified()).isFalse();
        assertThat(changed.verificationStatus()).isEqualTo(DriverVerificationStatus.PENDING);
        assertThat(find(env, id).blockers()).containsExactly(TransportBlocker.DRIVER_NOT_VERIFIED);
    }

    // ------------------------------------------------------------------ helpers

    private RouteResponse routeOf(Env env) {
        return ok(this.<List<RouteResponse>>exchange("/schools/" + env.schoolId() + "/routes", HttpMethod.GET, null, env.adminToken(),
                new ParameterizedTypeReference<>() {})).get(0);
    }

    private void makeReady(String platform, RouteResponse route) {
        inspect(platform, route.vehicleId(), true, TODAY.plusMonths(6));
        verifyDriver(platform, route.driverId());
    }

    private void inspect(String platform, Long vehicleId, boolean passed, LocalDate validUntil) {
        assertStatus(postInspection(platform, vehicleId,
                new RecordInspectionRequest(passed, passed, TODAY, validUntil, passed ? null : "Brakes worn")), HttpStatus.CREATED);
    }

    private ResponseEntity<ApiResponse<VehicleInspectionResponse>> postInspection(String token, Long vehicleId, RecordInspectionRequest body) {
        return exchange("/platform-admin/vehicles/" + vehicleId + "/inspections", HttpMethod.POST, body, token, new ParameterizedTypeReference<>() {});
    }

    private void verifyDriver(String platform, Long driverId) {
        ok(this.<DriverResponse>exchange("/platform-admin/drivers/" + driverId + "/verification", HttpMethod.PATCH,
                new UpdateDriverVerificationRequest(DriverVerificationStatus.VERIFIED), platform, new ParameterizedTypeReference<>() {}));
    }

    private ResponseEntity<ApiResponse<TransportRequestResponse>> create(Env env, String token, Long studentId, RouteResponse route, String email) {
        return exchange("/schools/" + env.schoolId() + "/transport-requests", HttpMethod.POST,
                new CreateTransportRequest(studentId, route.id(), route.stops().get(0).id(), email), token, new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<TransportApprovalResponse>> approveAsSchool(Env env, String token, Long id) {
        return exchange("/schools/" + env.schoolId() + "/transport-requests/" + id + "/approve", HttpMethod.POST, null, token,
                new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<TransportRequestResponse>> rejectAsSchool(Env env, String token, Long id, String reason) {
        return exchange("/schools/" + env.schoolId() + "/transport-requests/" + id + "/reject", HttpMethod.POST,
                new RejectTransportRequest(reason), token, new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<TransportRequestResponse>> approveAsPlatform(String token, Long id) {
        return exchange("/platform-admin/transport-requests/" + id + "/approve", HttpMethod.POST, null, token, new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<TransportRequestResponse>> rejectAsPlatform(String token, Long id, String reason) {
        return exchange("/platform-admin/transport-requests/" + id + "/reject", HttpMethod.POST, new RejectTransportRequest(reason), token,
                new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<PageResponse<TransportRequestResponse>>> list(Env env, String token) {
        return exchange("/schools/" + env.schoolId() + "/transport-requests", HttpMethod.GET, null, token, new ParameterizedTypeReference<>() {});
    }

    private TransportRequestResponse find(Env env, Long id) {
        return ok(list(env, env.adminToken())).content().stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    private Long studentChildId(Env env, Long studentId) {
        return ok(this.<StudentResponse>exchange("/schools/" + env.schoolId() + "/students/" + studentId, HttpMethod.GET, null, env.adminToken(),
                new ParameterizedTypeReference<>() {})).childId();
    }
}
