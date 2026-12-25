package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.people.dto.AssignChildRouteStopRequest;
import com.projectx.people.dto.ChildResponse;
import com.projectx.school.dto.RouteResponse;
import com.projectx.tracking.dto.DriverLocationBatch;
import com.projectx.tracking.dto.DriverLocationBatch.Point;
import com.projectx.tracking.dto.TripManifestEntry;
import com.projectx.tracking.dto.TripResponse;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;

/** The driver's manifest carries each child's stop so the app can work stop by stop. */
class TripManifestStopsTest extends SchoolAttendanceTestKit {

    @Test
    void manifestNamesEachChildsStopAndMarksItReachedOnceTheBusArrives() {
        Env env = buildEnv();
        Long assigned = env.childIds().get(0);
        Long routeId = ok(this.<TripResponse>exchange("/trips/" + env.tripId(), HttpMethod.GET, null, env.adminToken(),
                new ParameterizedTypeReference<>() {})).routeId();
        RouteResponse route = ok(this.<RouteResponse>exchange("/schools/" + env.schoolId() + "/routes/" + routeId,
                HttpMethod.GET, null, env.adminToken(), new ParameterizedTypeReference<>() {}));
        Long stopId = route.stops().get(0).id();
        ok(this.<ChildResponse>exchange("/schools/" + env.schoolId() + "/children/" + assigned + "/route-stop",
                HttpMethod.PUT, new AssignChildRouteStopRequest(routeId, stopId), env.adminToken(),
                new ParameterizedTypeReference<>() {}));
        TripManifestEntry entry = entryFor(env, assigned);
        assertThat(entry.routeStopId()).isEqualTo(stopId);
        assertThat(entry.stopLabel()).isEqualTo("Main Gate");
        assertThat(entry.stopSequence()).isEqualTo(1);
        assertThat(entry.stopReached()).isFalse();

        ok(this.<DriverLocationBatch.Result>exchange("/trips/" + env.tripId() + "/locations", HttpMethod.POST,
                new DriverLocationBatch(List.of(new Point(18.5301, 73.8601, 5.0, 0.0, 10.0, Instant.now()))),
                env.driverToken(), new ParameterizedTypeReference<>() {}));
        for (int i = 0; i < 50 && !entryFor(env, assigned).stopReached(); i++) {
            sleep(100);
        }
        assertThat(entryFor(env, assigned).stopReached()).isTrue();
    }

    private TripManifestEntry entryFor(Env env, Long childId) {
        return ok(this.<List<TripManifestEntry>>exchange("/trips/" + env.tripId() + "/manifest", HttpMethod.GET, null,
                env.driverToken(), new ParameterizedTypeReference<>() {}))
                .stream().filter(e -> e.childId().equals(childId)).findFirst().orElseThrow();
    }
}
