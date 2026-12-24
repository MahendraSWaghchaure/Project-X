package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.tracking.dto.DriverLocationBatch;
import com.projectx.tracking.dto.DriverLocationBatch.Point;
import com.projectx.tracking.service.GeoLookupCacheService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

/** The driver's phone acting as the bus GPS tracker: POST /trips/{id}/locations. */
class DriverPhoneLocationTest extends SchoolAttendanceTestKit {

    @Autowired
    private GeoLookupCacheService geoLookupCacheService;

    /**
     * Regression: the cached geofence lookups weren't Serializable, so the Redis cache write threw and
     * school/stop geofence evaluation failed on every ping of a live trip (no "near your stop" or
     * "reached school" alerts). Two calls = one cache write + one cache read.
     */
    @Test
    void geofenceLookupsCanBeCachedInRedis() {
        Env env = buildEnv();
        assertThat(geoLookupCacheService.getSchoolGeoInfo(env.schoolId())).isPresent();
        assertThat(geoLookupCacheService.getSchoolGeoInfo(env.schoolId()).orElseThrow().geofenceRadiusMeters()).isEqualTo(300);
    }

    @Test
    void assignedDriverCanUploadAndBadFixesAreDropped() {
        Env env = buildEnv();
        Instant now = Instant.now();
        var batch = new DriverLocationBatch(List.of(
                new Point(18.5301, 73.8601, 22.0, 90.0, 12.0, now.minusSeconds(20)),
                new Point(18.5305, 73.8605, 24.0, 92.0, 10.0, null),
                new Point(18.5310, 73.8610, 20.0, 95.0, 900.0, now),                     // too inaccurate
                new Point(18.5320, 73.8620, 20.0, 95.0, 10.0, now.minus(2, ChronoUnit.HOURS)))); // too old

        DriverLocationBatch.Result result = ok(this.<DriverLocationBatch.Result>exchange("/trips/" + env.tripId() + "/locations",
                HttpMethod.POST, batch, env.driverToken(), new ParameterizedTypeReference<>() {}));
        assertThat(result.accepted()).isEqualTo(2);
        assertThat(result.dropped()).isEqualTo(2);
    }

    @Test
    void onlyTheDriverRoleMayUploadAndPayloadIsValidated() {
        Env env = buildEnv();
        var one = new DriverLocationBatch(List.of(new Point(18.53, 73.86, null, null, null, null)));
        assertStatus(this.<DriverLocationBatch.Result>exchange("/trips/" + env.tripId() + "/locations", HttpMethod.POST, one,
                env.parentToken(), new ParameterizedTypeReference<>() {}), HttpStatus.FORBIDDEN);
        assertStatus(this.<DriverLocationBatch.Result>exchange("/trips/" + env.tripId() + "/locations", HttpMethod.POST,
                new DriverLocationBatch(List.of(new Point(123.0, 73.86, null, null, null, null))), env.driverToken(),
                new ParameterizedTypeReference<>() {}), HttpStatus.BAD_REQUEST);

        // A different school's driver can't post into this trip.
        Env other = buildEnv();
        assertStatus(this.<DriverLocationBatch.Result>exchange("/trips/" + env.tripId() + "/locations", HttpMethod.POST, one,
                other.driverToken(), new ParameterizedTypeReference<>() {}), HttpStatus.FORBIDDEN);
    }
}
