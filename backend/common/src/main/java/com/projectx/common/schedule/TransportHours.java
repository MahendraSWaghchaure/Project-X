package com.projectx.common.schedule;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Tells the frequent background jobs whether there is any point in querying the database now. The hosted
 * Postgres bills by the hour it is awake and only sleeps after 5 quiet minutes, so a job polling all night
 * uses up the monthly allowance. Jobs run during school transport hours, and also for a while after any
 * ride activity, so a bus running late or on a holiday is still watched.
 */
@Component
public class TransportHours {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final Set<DayOfWeek> days;
    private final LocalTime start;
    private final LocalTime end;
    private final Duration activityGrace;
    private final Clock clock;
    private volatile Instant lastRideActivity;

    @Autowired
    public TransportHours(@Value("${projectx.transport-hours.days}") Set<DayOfWeek> days,
                          @Value("${projectx.transport-hours.start}") String start,
                          @Value("${projectx.transport-hours.end}") String end,
                          @Value("${projectx.transport-hours.activity-grace-minutes}") long activityGraceMinutes) {
        this(days, LocalTime.parse(start), LocalTime.parse(end), Duration.ofMinutes(activityGraceMinutes), Clock.systemUTC());
    }

    TransportHours(Set<DayOfWeek> days, LocalTime start, LocalTime end, Duration activityGrace, Clock clock) {
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException("projectx.transport-hours.start must be before end");
        }
        this.days = Set.copyOf(days);
        this.start = start;
        this.end = end;
        this.activityGrace = activityGrace;
        this.clock = clock;
        // A restart counts as activity: work left behind by a crash is then picked up straight away, even at night.
        this.lastRideActivity = clock.instant();
    }

    /** Call when a bus on a trip reports its location or a driver marks a child. */
    public void recordRideActivity() {
        lastRideActivity = clock.instant();
    }

    public boolean isActive() {
        if (clock.instant().isBefore(lastRideActivity.plus(activityGrace))) {
            return true;
        }
        ZonedDateTime now = clock.instant().atZone(ZONE);
        LocalTime time = now.toLocalTime();
        return days.contains(now.getDayOfWeek()) && !time.isBefore(start) && time.isBefore(end);
    }
}
