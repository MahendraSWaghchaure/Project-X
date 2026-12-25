package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.people.dto.AssignChildRouteStopRequest;
import com.projectx.people.dto.ChildResponse;
import com.projectx.school.dto.RouteResponse;
import com.projectx.tracking.dto.DriverLocationBatch;
import com.projectx.tracking.dto.DriverLocationBatch.Point;
import com.projectx.tracking.dto.RideEtaResponse;
import com.projectx.tracking.dto.RideEtaResponse.RideEtaStatus;
import com.projectx.tracking.dto.TripResponse;
import java.time.Instant;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

/** GET /parents/me/children/{childId}/eta - the parent home screen's "bus reaches your stop in N minutes". */
class RideEtaTest extends SchoolAttendanceTestKit {

    @Test
    void walksThroughEveryStatusOfARunningTrip() {
        Env env = buildEnv();
        Long childId = env.childIds().get(0);

        // Not on a route yet.
        assertThat(eta(env, childId).status()).isEqualTo(RideEtaStatus.NO_ROUTE);

        Long stopId = assignToTripRouteStop(env, childId);

        // The trip is running, but the bus hasn't sent a position yet.
        RideEtaResponse waiting = eta(env, childId);
        assertThat(waiting.status()).isEqualTo(RideEtaStatus.NO_LOCATION);
        assertThat(waiting.routeStopId()).isEqualTo(stopId);
        assertThat(waiting.stopLabel()).isEqualTo("Main Gate");
        assertThat(waiting.tripId()).isEqualTo(env.tripId());

        // About 1.1 km south of the stop at 18.53, 73.86.
        sendLocation(env, 18.52, 73.86, 30.0);
        RideEtaResponse enRoute = awaitEta(env, childId, r -> r.status() == RideEtaStatus.EN_ROUTE);
        assertThat(enRoute.minutes()).isBetween(2, 4);
        assertThat(enRoute.stopsAway()).isZero();
        assertThat(enRoute.distanceMeters()).isBetween(1300, 1600);
        assertThat(enRoute.locationRecordedAt()).isNotNull();

        // Inside the stop's 150 m radius: the geofence marks the stop reached.
        sendLocation(env, 18.5301, 73.8601, 5.0);
        assertThat(awaitEta(env, childId, r -> r.status() == RideEtaStatus.ARRIVED).minutes()).isNull();

        // Once the trip ends there is nothing to estimate.
        ok(this.<TripResponse>exchange("/trips/" + env.tripId() + "/complete", HttpMethod.POST, null, env.driverToken(),
                new ParameterizedTypeReference<>() {}));
        assertThat(eta(env, childId).status()).isEqualTo(RideEtaStatus.NO_ACTIVE_TRIP);
    }

    @Test
    void onlyTheChildsGuardianMayAsk() {
        Env env = buildEnv();
        Long childId = env.childIds().get(0);
        String strangerParent = newParent(env.schoolId(), env.adminToken());
        assertStatus(this.<RideEtaResponse>exchange("/parents/me/children/" + childId + "/eta", HttpMethod.GET, null,
                strangerParent, new ParameterizedTypeReference<>() {}), HttpStatus.FORBIDDEN);
        assertStatus(this.<RideEtaResponse>exchange("/parents/me/children/" + childId + "/eta", HttpMethod.GET, null,
                env.driverToken(), new ParameterizedTypeReference<>() {}), HttpStatus.FORBIDDEN);
        assertStatus(this.<RideEtaResponse>exchange("/parents/me/children/" + childId + "/eta", HttpMethod.GET, null,
                null, new ParameterizedTypeReference<>() {}), HttpStatus.UNAUTHORIZED);
    }

    private Long assignToTripRouteStop(Env env, Long childId) {
        Long routeId = ok(this.<TripResponse>exchange("/trips/" + env.tripId(), HttpMethod.GET, null, env.adminToken(),
                new ParameterizedTypeReference<>() {})).routeId();
        RouteResponse route = ok(this.<RouteResponse>exchange("/schools/" + env.schoolId() + "/routes/" + routeId, HttpMethod.GET,
                null, env.adminToken(), new ParameterizedTypeReference<>() {}));
        Long stopId = route.stops().get(0).id();
        ok(this.<ChildResponse>exchange("/schools/" + env.schoolId() + "/children/" + childId + "/route-stop", HttpMethod.PUT,
                new AssignChildRouteStopRequest(routeId, stopId), env.adminToken(), new ParameterizedTypeReference<>() {}));
        return stopId;
    }

    private void sendLocation(Env env, double latitude, double longitude, double speedKmh) {
        ok(this.<DriverLocationBatch.Result>exchange("/trips/" + env.tripId() + "/locations", HttpMethod.POST,
                new DriverLocationBatch(List.of(new Point(latitude, longitude, speedKmh, 0.0, 10.0, Instant.now()))),
                env.driverToken(), new ParameterizedTypeReference<>() {}));
    }

    private RideEtaResponse eta(Env env, Long childId) {
        return ok(this.<RideEtaResponse>exchange("/parents/me/children/" + childId + "/eta", HttpMethod.GET, null,
                env.parentToken(), new ParameterizedTypeReference<>() {}));
    }

    /** Location caching and geofencing run asynchronously after the upload, so poll briefly. */
    private RideEtaResponse awaitEta(Env env, Long childId, Predicate<RideEtaResponse> done) {
        RideEtaResponse last = null;
        for (int i = 0; i < 50; i++) {
            last = eta(env, childId);
            if (done.test(last)) {
                return last;
            }
            sleep(100);
        }
        throw new AssertionError("ETA never reached the expected state; last was " + last);
    }
}
