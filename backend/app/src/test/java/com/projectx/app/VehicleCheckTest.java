package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.common.web.ApiResponse;
import com.projectx.common.web.PageResponse;
import com.projectx.tracking.domain.VehicleCheckItem;
import com.projectx.tracking.dto.SubmitVehicleCheckRequest;
import com.projectx.tracking.dto.SubmitVehicleCheckRequest.ItemResult;
import com.projectx.tracking.dto.VehicleCheckResponse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** The driver's pre-trip vehicle check: PUT/GET /trips/{id}/vehicle-check and the school's daily list. */
class VehicleCheckTest extends SchoolAttendanceTestKit {

    @Test
    void driverRecordsThenRedoesTodaysCheckAndTheSchoolSeesIt() {
        Env env = buildEnv();
        assertThat(today(env, env.driverToken())).isNull();

        VehicleCheckResponse passed = ok(submit(env, env.driverToken(), allExcept(Set.of()), null));
        assertThat(passed.allPassed()).isTrue();
        assertThat(passed.failedItems()).isEmpty();
        assertThat(passed.tripId()).isEqualTo(env.tripId());

        // A redo on the same day replaces the earlier result instead of adding a second row.
        VehicleCheckResponse redo = ok(submit(env, env.driverToken(),
                allExcept(Set.of(VehicleCheckItem.TYRES, VehicleCheckItem.FIRST_AID_KIT)), "  Rear tyre worn; kit missing  "));
        assertThat(redo.id()).isEqualTo(passed.id());
        assertThat(redo.allPassed()).isFalse();
        assertThat(redo.failedItems()).containsExactly(VehicleCheckItem.TYRES, VehicleCheckItem.FIRST_AID_KIT);
        assertThat(redo.notes()).isEqualTo("Rear tyre worn; kit missing");

        assertThat(today(env, env.adminToken()).id()).isEqualTo(passed.id());
        PageResponse<VehicleCheckResponse> list = ok(this.<PageResponse<VehicleCheckResponse>>exchange(
                "/schools/" + env.schoolId() + "/vehicle-checks", HttpMethod.GET, null, env.adminToken(),
                new ParameterizedTypeReference<>() {}));
        assertThat(list.content()).extracting(VehicleCheckResponse::id).containsExactly(passed.id());
        assertThat(list.content().get(0).allPassed()).isFalse();
    }

    @Test
    void incompleteOrUnexplainedChecksAreRejected() {
        Env env = buildEnv();
        // A failed item needs a note.
        assertStatus(submit(env, env.driverToken(), allExcept(Set.of(VehicleCheckItem.BRAKES)), " "), HttpStatus.BAD_REQUEST);
        // Every item must be answered.
        var missingOne = allExcept(Set.of()).subList(1, VehicleCheckItem.values().length);
        assertStatus(submit(env, env.driverToken(), missingOne, null), HttpStatus.BAD_REQUEST);
        // No item twice.
        var duplicated = new ArrayList<>(allExcept(Set.of()));
        duplicated.set(1, new ItemResult(VehicleCheckItem.BRAKES, true));
        assertStatus(submit(env, env.driverToken(), duplicated, null), HttpStatus.BAD_REQUEST);
        assertThat(today(env, env.driverToken())).isNull();
    }

    @Test
    void onlyTheTripsDriverMayRecordAndOnlyItsSchoolMayRead() {
        Env env = buildEnv();
        Env other = buildEnv();
        assertStatus(submit(env, env.parentToken(), allExcept(Set.of()), null), HttpStatus.FORBIDDEN);
        assertStatus(submit(env, env.adminToken(), allExcept(Set.of()), null), HttpStatus.FORBIDDEN);
        assertStatus(submit(env, other.driverToken(), allExcept(Set.of()), null), HttpStatus.FORBIDDEN);
        assertStatus(this.<PageResponse<VehicleCheckResponse>>exchange("/schools/" + env.schoolId() + "/vehicle-checks",
                HttpMethod.GET, null, other.adminToken(), new ParameterizedTypeReference<>() {}), HttpStatus.FORBIDDEN);
        assertStatus(this.<VehicleCheckResponse>exchange("/trips/" + env.tripId() + "/vehicle-check", HttpMethod.GET, null,
                env.parentToken(), new ParameterizedTypeReference<>() {}), HttpStatus.FORBIDDEN);
    }

    private static List<ItemResult> allExcept(Set<VehicleCheckItem> failing) {
        return Arrays.stream(VehicleCheckItem.values()).map(i -> new ItemResult(i, !failing.contains(i))).toList();
    }

    private ResponseEntity<ApiResponse<VehicleCheckResponse>> submit(Env env, String token, List<ItemResult> items, String notes) {
        return exchange("/trips/" + env.tripId() + "/vehicle-check", HttpMethod.PUT,
                new SubmitVehicleCheckRequest(items, notes), token, new ParameterizedTypeReference<>() {});
    }

    private VehicleCheckResponse today(Env env, String token) {
        return ok(this.<VehicleCheckResponse>exchange("/trips/" + env.tripId() + "/vehicle-check", HttpMethod.GET, null,
                token, new ParameterizedTypeReference<>() {}));
    }
}
