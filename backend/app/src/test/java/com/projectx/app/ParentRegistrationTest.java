package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.attendance.domain.TransportRequestStatus;
import com.projectx.attendance.dto.ParentRegistrationDtos.CompleteRegistrationRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.HelpReceipt;
import com.projectx.attendance.dto.ParentRegistrationDtos.HelpRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.HelpRequestResponse;
import com.projectx.attendance.dto.ParentRegistrationDtos.MatchedStudent;
import com.projectx.attendance.dto.ParentRegistrationDtos.StartRegistrationRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.StartRegistrationResponse;
import com.projectx.attendance.dto.ParentRegistrationDtos.VerifyCodeRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.VerifyCodeResponse;
import com.projectx.attendance.dto.StudentDtos.StudentRequest;
import com.projectx.attendance.dto.StudentDtos.StudentResponse;
import com.projectx.attendance.dto.TransportRequestDtos.ChooseRouteRequest;
import com.projectx.attendance.dto.TransportRequestDtos.CreateTransportRequest;
import com.projectx.attendance.dto.TransportRequestDtos.MyTransportRequestResponse;
import com.projectx.attendance.dto.TransportRequestDtos.RejectTransportRequest;
import com.projectx.attendance.dto.TransportRequestDtos.TransportApprovalResponse;
import com.projectx.attendance.dto.TransportRequestDtos.TransportRequestResponse;
import com.projectx.attendance.service.ParentRegistrationCleanupJob;
import com.projectx.attendance.service.SchoolTime;
import com.projectx.common.web.ApiResponse;
import com.projectx.common.web.PageResponse;
import com.projectx.identity.dto.TokenResponse;
import com.projectx.people.domain.DriverVerificationStatus;
import com.projectx.people.dto.ChildResponse;
import com.projectx.people.dto.DriverResponse;
import com.projectx.people.dto.UpdateDriverVerificationRequest;
import com.projectx.school.dto.RouteResponse;
import com.projectx.school.dto.SchoolDirectoryEntry;
import com.projectx.school.dto.SchoolResponse;
import com.projectx.school.dto.VehicleInspectionDtos.RecordInspectionRequest;
import com.projectx.school.dto.VehicleInspectionDtos.VehicleInspectionResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

/** A parent signs up by proving the school's record holds their number, then asks for the bus. */
class ParentRegistrationTest extends SchoolAttendanceTestKit {

    private static final String PASSWORD = "Sunju#Test2026";

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ParentRegistrationCleanupJob cleanupJob;

    @Test
    void aParentRegistersAndTheChildGetsOnTheBusAfterBothApprovals() {
        Env env = buildEnv();
        String phone = newPhone();
        StudentResponse asha = student(env, "Asha", phone, null);
        StudentResponse ravi = student(env, "Ravi", "+91" + phone, null);
        student(env, "Stranger", newPhone(), null);

        // Written with a leading zero here, and two other ways on the records: all the same number.
        StartRegistrationResponse start = ok(start(env.schoolId(), "0" + phone));
        VerifyCodeResponse verified = ok(verify(start.token(), start.devCode()));
        assertThat(verified.students()).extracting(MatchedStudent::id).containsExactly(asha.id(), ravi.id());
        assertThat(verified.students()).allMatch(MatchedStudent::available);

        String email = unique("selfreg") + "@test.example";
        String parent = ok(complete(start.token(), email, List.of(asha.id()))).accessToken();
        MyTransportRequestResponse mine = ok(mine(parent)).get(0);
        assertThat(mine.status()).isEqualTo(TransportRequestStatus.NEEDS_ROUTE);
        assertThat(mine.studentName()).isEqualTo("Asha Student");
        assertThat(children(parent)).isEmpty();

        TransportRequestResponse seen = find(env, mine.id());
        assertThat(seen.homeAddress()).isEqualTo("12 Lake Road, Pune");
        assertThat(seen.homeLatitude()).isEqualTo(18.52);
        assertThat(seen.homeLongitude()).isEqualTo(73.85);
        assertThat(seen.parentNote()).isEqualTo("Mornings only");
        assertThat(seen.routeId()).isNull();

        // No approval can skip the route, and the platform's "no" sends it back to the school instead of ending it.
        String platform = platformAdminToken();
        RouteResponse route = routeOf(env);
        assertStatus(approveAsPlatform(platform, mine.id()), HttpStatus.CONFLICT);
        assertStatus(approveAsSchool(env, mine.id()), HttpStatus.CONFLICT);
        ok(chooseRoute(env, env.adminToken(), mine.id(), route));
        assertStatus(chooseRoute(env, env.adminToken(), mine.id(), route), HttpStatus.CONFLICT);
        TransportRequestResponse sentBack = ok(this.<TransportRequestResponse>exchange(
                "/platform-admin/transport-requests/" + mine.id() + "/reject", HttpMethod.POST, new RejectTransportRequest("Bus too old"),
                platform, new ParameterizedTypeReference<>() {}));
        assertThat(sentBack.status()).isEqualTo(TransportRequestStatus.NEEDS_ROUTE);
        assertThat(sentBack.homeAddress()).as("the platform does not need the home address").isNull();
        assertThat(ok(mine(parent)).get(0).rejectionReason()).isNull();

        ok(chooseRoute(env, env.adminToken(), mine.id(), route));
        makeReady(platform, route);
        ok(approveAsPlatform(platform, mine.id()));
        TransportApprovalResponse done = ok(approveAsSchool(env, mine.id()));
        assertThat(done.inviteToken()).as("the parent already has a password").isNull();
        assertThat(children(parent)).extracting(ChildResponse::id).containsExactly(done.childId());
        assertThat(children(parent).get(0).routeId()).isEqualTo(route.id());
        assertThat(ok(mine(parent)).get(0).status()).isEqualTo(TransportRequestStatus.APPROVED);
    }

    @Test
    void aNumberThatMatchesNobodyLooksExactlyLikeOneThatDoes() {
        Env env = buildEnv();
        String known = newPhone();
        String unknown = newPhone();
        student(env, "Known", known, null);
        Env other = buildEnv();

        StartRegistrationResponse match = ok(start(env.schoolId(), known));
        StartRegistrationResponse noMatch = ok(start(env.schoolId(), unknown));
        StartRegistrationResponse wrongSchool = ok(start(other.schoolId(), known));
        assertThat(noMatch.devCode()).isNull();
        assertThat(wrongSchool.devCode()).isNull();
        assertThat(noMatch.token()).hasSameSizeAs(match.token());

        String wrong = match.devCode().equals("000000") ? "000001" : "000000";
        for (int i = 0; i < 5; i++) {
            var a = verify(match.token(), wrong);
            var b = verify(noMatch.token(), wrong);
            assertStatus(a, HttpStatus.BAD_REQUEST);
            assertStatus(b, HttpStatus.BAD_REQUEST);
            assertThat(a.getBody().error().message()).isEqualTo(b.getBody().error().message());
        }
        // Out of guesses: even the right code is refused now.
        assertStatus(verify(match.token(), match.devCode()), HttpStatus.GONE);
        assertStatus(verify(noMatch.token(), wrong), HttpStatus.GONE);
    }

    @Test
    void anotherCountrysNumberWithTheSameEndingIsNotAMatch() {
        Env env = buildEnv();
        String phone = newPhone();
        student(env, "Local", phone, null);
        assertThat(ok(start(env.schoolId(), "+1" + phone)).devCode()).isNull();
    }

    @Test
    void aNumberSharedByAWholeClassOpensNothing() {
        Env env = buildEnv();
        String office = newPhone();
        for (int i = 0; i < 9; i++) {
            student(env, "Kid" + (char) ('A' + i), office, null);
        }
        assertThat(ok(start(env.schoolId(), office)).devCode()).isNull();
    }

    @Test
    void codesPerNumberAreCappedForTheDay() {
        Env env = buildEnv();
        String phone = newPhone();
        for (int i = 0; i < 5; i++) {
            ok(start(env.schoolId(), phone));
        }
        // Writing the number differently is not a way round it.
        assertStatus(start(env.schoolId(), "+91" + phone), HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void expiredAndUnverifiedSessionsAreRefused() {
        Env env = buildEnv();
        String phone = newPhone();
        Long studentId = student(env, "Expiry", phone, null).id();
        String email = unique("expiry") + "@test.example";

        StartRegistrationResponse unverified = ok(start(env.schoolId(), phone));
        assertStatus(complete(unverified.token(), email, List.of(studentId)), HttpStatus.GONE);
        assertStatus(complete("made-up-token", email, List.of(studentId)), HttpStatus.GONE);
        jdbc.update("UPDATE parent_registrations SET expires_at = now() - interval '1 second' WHERE phone = ?", "91" + phone);
        assertStatus(verify(unverified.token(), unverified.devCode()), HttpStatus.GONE);

        StartRegistrationResponse verified = ok(start(env.schoolId(), phone));
        ok(verify(verified.token(), verified.devCode()));
        assertStatus(verify(verified.token(), verified.devCode()), HttpStatus.GONE);
        jdbc.update("UPDATE parent_registrations SET expires_at = now() - interval '1 second' WHERE phone = ?", "91" + phone);
        assertStatus(complete(verified.token(), email, List.of(studentId)), HttpStatus.GONE);

        jdbc.update("UPDATE parent_registrations SET created_at = now() - interval '3 days' WHERE phone = ?", "91" + phone);
        cleanupJob.deleteOld();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM parent_registrations WHERE phone = ?", Long.class, "91" + phone)).isZero();
    }

    @Test
    void onlyTheirOwnFreeChildrenCanBeChosenAndAMistakeCanBeCorrected() {
        Env env = buildEnv();
        String phone = newPhone();
        Long own = student(env, "Own", phone, null).id();
        Long waiting = student(env, "Waiting", phone, null).id();
        Long foreign = student(env, "Foreign", newPhone(), null).id();
        RouteResponse route = routeOf(env);
        ok(this.<TransportRequestResponse>exchange("/schools/" + env.schoolId() + "/transport-requests", HttpMethod.POST,
                new CreateTransportRequest(waiting, route.id(), route.stops().get(0).id(), unique("office") + "@test.example"),
                env.adminToken(), new ParameterizedTypeReference<>() {}));

        StartRegistrationResponse start = ok(start(env.schoolId(), phone));
        VerifyCodeResponse verified = ok(verify(start.token(), start.devCode()));
        assertThat(verified.students()).filteredOn(s -> !s.available()).extracting(MatchedStudent::id).containsExactly(waiting);

        String email = unique("choose") + "@test.example";
        assertStatus(complete(start.token(), email, List.of(own, foreign)), HttpStatus.NOT_FOUND);
        assertStatus(complete(start.token(), email, List.of(own, waiting)), HttpStatus.CONFLICT);
        assertStatus(complete(start.token(), PLATFORM_ADMIN_EMAIL, List.of(own)), HttpStatus.CONFLICT);
        // None of those left an account behind or used up the session.
        assertStatus(complete(start.token(), email, List.of(own)), HttpStatus.CREATED);
        assertStatus(complete(start.token(), unique("again") + "@test.example", List.of(own)), HttpStatus.GONE);
    }

    @Test
    void consentAndASensiblePasswordAreRequired() {
        Env env = buildEnv();
        String phone = newPhone();
        Long id = student(env, "Consent", phone, null).id();
        StartRegistrationResponse start = ok(start(env.schoolId(), phone));
        ok(verify(start.token(), start.devCode()));
        String email = unique("consent") + "@test.example";
        for (var bad : List.of(
                form(start.token(), email, PASSWORD, List.of(id), false),
                form(start.token(), email, "password", List.of(id), true),
                form(start.token(), "not-an-email", PASSWORD, List.of(id), true),
                form(start.token(), email, PASSWORD, List.of(), true))) {
            assertStatus(complete(bad), HttpStatus.BAD_REQUEST);
        }
        assertStatus(start(env.schoolId(), "not-a-phone"), HttpStatus.BAD_REQUEST);
        assertStatus(start(Long.MAX_VALUE, phone), HttpStatus.NOT_FOUND);
    }

    @Test
    void submittingTwiceAtOnceCreatesOneAccount() {
        Env env = buildEnv();
        String phone = newPhone();
        Long id = student(env, "Twice", phone, null).id();
        StartRegistrationResponse start = ok(start(env.schoolId(), phone));
        ok(verify(start.token(), start.devCode()));
        List<Integer> results = Stream.generate(() -> CompletableFuture.supplyAsync(
                        () -> complete(start.token(), unique("race") + "@test.example", List.of(id)).getStatusCode().value()))
                .limit(4).toList().stream().map(CompletableFuture::join).toList();
        assertThat(results).containsOnlyOnce(201);
        assertThat(results.stream().filter(s -> s != 201)).containsOnly(410);
    }

    @Test
    void aParentSeesAndCancelsOnlyTheirOwnRequests() {
        Env env = buildEnv();
        String parent = registered(env, "Mine");
        String stranger = registered(env, "Theirs");
        Long id = ok(mine(parent)).get(0).id();

        assertStatus(cancel(stranger, id), HttpStatus.NOT_FOUND);
        assertStatus(cancel(env.adminToken(), id), HttpStatus.FORBIDDEN);
        assertStatus(cancel(null, id), HttpStatus.UNAUTHORIZED);
        assertThat(ok(cancel(parent, id)).status()).isEqualTo(TransportRequestStatus.CANCELLED);
        assertStatus(cancel(parent, id), HttpStatus.CONFLICT);
        assertStatus(chooseRoute(env, env.adminToken(), id, routeOf(env)), HttpStatus.CONFLICT);
    }

    @Test
    void onlyThatSchoolsAdminPicksTheRouteAndItMustBeTheirs() {
        Env env = buildEnv();
        Env other = buildEnv();
        Long id = ok(mine(registered(env, "Route"))).get(0).id();
        for (String token : List.of(platformAdminToken(), env.teacherToken(), env.parentToken(), env.driverToken(), other.adminToken())) {
            assertStatus(chooseRoute(env, token, id, routeOf(env)), HttpStatus.FORBIDDEN);
        }
        assertStatus(chooseRoute(other, other.adminToken(), id, routeOf(other)), HttpStatus.NOT_FOUND);
        assertStatus(chooseRoute(env, env.adminToken(), id, routeOf(other)), HttpStatus.NOT_FOUND);
    }

    @Test
    void helpMessagesReachOnlyThatSchoolsOffice() {
        Env env = buildEnv();
        Env other = buildEnv();
        String phone = newPhone();
        assertStatus(help(new HelpRequest(env.schoolId(), "Bot", phone, "Kid", null, "http://spam")), HttpStatus.CREATED);
        assertThat(ok(helpList(env, env.adminToken())).content()).isEmpty();
        for (int i = 0; i < 3; i++) {
            ok(help(new HelpRequest(env.schoolId(), "Meera\u0007", phone, "Asha", "3 A", null)));
        }
        assertStatus(help(new HelpRequest(env.schoolId(), "Meera", phone, "Asha", "3 A", null)), HttpStatus.TOO_MANY_REQUESTS);

        HelpRequestResponse first = ok(helpList(env, env.adminToken())).content().get(0);
        assertThat(first.parentName()).isEqualTo("Meera");
        for (String token : List.of(platformAdminToken(), env.teacherToken(), env.parentToken(), other.adminToken())) {
            assertStatus(helpList(env, token), HttpStatus.FORBIDDEN);
        }
        assertStatus(handled(other, first.id()), HttpStatus.NOT_FOUND);
        ok(handled(env, first.id()));
        assertThat(ok(helpList(env, env.adminToken())).content()).hasSize(2);
    }

    @Test
    void theSchoolSearchShowsOnlyActiveSchoolsAndNeedsThreeLetters() {
        String adminEmail = unique("dir") + "@test.example";
        String platform = platformAdminToken();
        Long id = createSchool(platform, adminEmail);
        String name = ok(this.<SchoolResponse>exchange("/schools/" + id, HttpMethod.GET, null, platform, new ParameterizedTypeReference<>() {})).name();

        assertThat(search(name.toUpperCase())).extracting(SchoolDirectoryEntry::id).containsExactly(id);
        assertThat(search("Pu")).isEmpty();
        assertThat(search("%%%")).isEmpty();
        assertThat(search("Pune").size()).isBetween(1, 10);
        jdbc.update("UPDATE schools SET status = 'SUSPENDED' WHERE id = ?", id);
        assertThat(search(name)).isEmpty();
        assertStatus(start(id, newPhone()), HttpStatus.NOT_FOUND);
    }

    @Test
    void theCodeIsNeverWrittenToTheNotificationLog() {
        Env env = buildEnv();
        String phone = newPhone();
        String email = unique("logged") + "@test.example";
        student(env, "Logged", phone, email);
        String code = ok(start(env.schoolId(), phone)).devCode();
        String masked = "l***" + email.substring(email.indexOf('@'));
        List<String> bodies = List.of();
        for (int i = 0; i < 50 && bodies.isEmpty(); i++) {
            sleep(100);
            bodies = jdbc.queryForList("SELECT body FROM notification_records WHERE template_key = 'registration.CODE' "
                    + "AND recipient_contact = ?", String.class, "******" + phone.substring(6));
        }
        assertThat(bodies).isNotEmpty().allSatisfy(b -> assertThat(b).startsWith("[code]").doesNotContain(code));
        sleep(300);
        assertThat(jdbc.queryForList("SELECT body FROM notification_records WHERE template_key = 'registration.CODE' "
                + "AND recipient_contact = ?", String.class, masked)).isNotEmpty()
                .allSatisfy(b -> assertThat(b).doesNotContain(code));
    }

    // ------------------------------------------------------------------ helpers

    private static String newPhone() {
        return "7" + ThreadLocalRandom.current().nextLong(100_000_000L, 1_000_000_000L);
    }

    private StudentResponse student(Env env, String first, String phone, String email) {
        return ok(this.<StudentResponse>exchange("/schools/" + env.schoolId() + "/students", HttpMethod.POST,
                new StudentRequest(env.classroomId(), null, first, "Student", null, null, "Guardian", phone, email, false, null, null),
                env.adminToken(), new ParameterizedTypeReference<>() {}));
    }

    private String registered(Env env, String childName) {
        String phone = newPhone();
        Long id = student(env, childName, phone, null).id();
        StartRegistrationResponse start = ok(start(env.schoolId(), phone));
        ok(verify(start.token(), start.devCode()));
        return ok(complete(start.token(), unique("reg") + "@test.example", List.of(id))).accessToken();
    }

    private List<SchoolDirectoryEntry> search(String q) {
        return ok(this.<List<SchoolDirectoryEntry>>exchange("/public/schools?q=" + q, HttpMethod.GET, null, null, new ParameterizedTypeReference<>() {}));
    }

    private ResponseEntity<ApiResponse<StartRegistrationResponse>> start(Long schoolId, String phone) {
        return exchange("/public/parent-registrations", HttpMethod.POST, new StartRegistrationRequest(schoolId, phone), null,
                new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<VerifyCodeResponse>> verify(String token, String code) {
        return exchange("/public/parent-registrations/verify", HttpMethod.POST, new VerifyCodeRequest(token, code), null,
                new ParameterizedTypeReference<>() {});
    }

    private static CompleteRegistrationRequest form(String token, String email, String password, List<Long> ids, boolean consent) {
        return new CompleteRegistrationRequest(token, ids, "Meera", "Rao", email, password, "12 Lake Road, Pune", 18.52, 73.85,
                "Mornings only", consent);
    }

    private ResponseEntity<ApiResponse<TokenResponse>> complete(String token, String email, List<Long> ids) {
        return complete(form(token, email, PASSWORD, ids, true));
    }

    private ResponseEntity<ApiResponse<TokenResponse>> complete(CompleteRegistrationRequest body) {
        return exchange("/public/parent-registrations/complete", HttpMethod.POST, body, null, new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<HelpReceipt>> help(HelpRequest body) {
        return exchange("/public/parent-registrations/help", HttpMethod.POST, body, null, new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<PageResponse<HelpRequestResponse>>> helpList(Env env, String token) {
        return exchange("/schools/" + env.schoolId() + "/parent-help-requests", HttpMethod.GET, null, token, new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<HelpRequestResponse>> handled(Env env, Long id) {
        return exchange("/schools/" + env.schoolId() + "/parent-help-requests/" + id + "/handled", HttpMethod.POST, null, env.adminToken(),
                new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<List<MyTransportRequestResponse>>> mine(String token) {
        return exchange("/parents/me/transport-requests", HttpMethod.GET, null, token, new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<MyTransportRequestResponse>> cancel(String token, Long id) {
        return exchange("/parents/me/transport-requests/" + id + "/cancel", HttpMethod.POST, null, token, new ParameterizedTypeReference<>() {});
    }

    private List<ChildResponse> children(String token) {
        return ok(this.<List<ChildResponse>>exchange("/parents/me/children", HttpMethod.GET, null, token, new ParameterizedTypeReference<>() {}));
    }

    private ResponseEntity<ApiResponse<TransportRequestResponse>> chooseRoute(Env env, String token, Long id, RouteResponse route) {
        return exchange("/schools/" + env.schoolId() + "/transport-requests/" + id + "/route", HttpMethod.POST,
                new ChooseRouteRequest(route.id(), route.stops().get(0).id()), token, new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<TransportRequestResponse>> approveAsPlatform(String token, Long id) {
        return exchange("/platform-admin/transport-requests/" + id + "/approve", HttpMethod.POST, null, token, new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<TransportApprovalResponse>> approveAsSchool(Env env, Long id) {
        return exchange("/schools/" + env.schoolId() + "/transport-requests/" + id + "/approve", HttpMethod.POST, null, env.adminToken(),
                new ParameterizedTypeReference<>() {});
    }

    private TransportRequestResponse find(Env env, Long id) {
        return ok(this.<PageResponse<TransportRequestResponse>>exchange("/schools/" + env.schoolId() + "/transport-requests", HttpMethod.GET,
                null, env.adminToken(), new ParameterizedTypeReference<>() {})).content().stream()
                .filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    private RouteResponse routeOf(Env env) {
        return ok(this.<List<RouteResponse>>exchange("/schools/" + env.schoolId() + "/routes", HttpMethod.GET, null, env.adminToken(),
                new ParameterizedTypeReference<>() {})).get(0);
    }

    private void makeReady(String platform, RouteResponse route) {
        LocalDate today = SchoolTime.today();
        assertStatus(this.<VehicleInspectionResponse>exchange("/platform-admin/vehicles/" + route.vehicleId() + "/inspections", HttpMethod.POST,
                new RecordInspectionRequest(true, true, today, today.plusMonths(6), null), platform, new ParameterizedTypeReference<>() {}),
                HttpStatus.CREATED);
        ok(this.<DriverResponse>exchange("/platform-admin/drivers/" + route.driverId() + "/verification", HttpMethod.PATCH,
                new UpdateDriverVerificationRequest(DriverVerificationStatus.VERIFIED), platform, new ParameterizedTypeReference<>() {}));
    }
}
