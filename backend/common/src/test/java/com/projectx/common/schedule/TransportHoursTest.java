package com.projectx.common.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;

class TransportHoursTest {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int MONDAY = 4;
    private static final int SUNDAY = 10;

    private final MovableClock clock = new MovableClock();

    @Test
    void activeOnlyBetweenStartAndEndInIndiaTime() {
        TransportHours hours = startedLongAgo();
        assertThat(activeAt(hours, MONDAY, 5, 59)).isFalse();
        assertThat(activeAt(hours, MONDAY, 6, 0)).isTrue();
        assertThat(activeAt(hours, MONDAY, 18, 59)).isTrue();
        assertThat(activeAt(hours, MONDAY, 19, 0)).isFalse();
    }

    @Test
    void inactiveOnSunday() {
        assertThat(activeAt(startedLongAgo(), SUNDAY, 10, 0)).isFalse();
    }

    @Test
    void rideActivityKeepsItActiveOutsideHoursUntilTheGraceEnds() {
        TransportHours hours = startedLongAgo();
        clock.now = at(SUNDAY, 21, 0);
        hours.recordRideActivity();
        assertThat(activeAt(hours, SUNDAY, 21, 9)).isTrue();
        assertThat(activeAt(hours, SUNDAY, 21, 10)).isFalse();
    }

    @Test
    void restartAtNightIsActiveForTheGracePeriod() {
        clock.now = at(MONDAY, 23, 0);
        TransportHours hours = create(LocalTime.of(6, 0), LocalTime.of(19, 0));
        assertThat(activeAt(hours, MONDAY, 23, 5)).isTrue();
        assertThat(activeAt(hours, MONDAY, 23, 10)).isFalse();
    }

    @Test
    void rejectsAWindowThatEndsBeforeItStarts() {
        assertThatThrownBy(() -> create(LocalTime.of(19, 0), LocalTime.of(6, 0))).isInstanceOf(IllegalArgumentException.class);
    }

    private TransportHours startedLongAgo() {
        clock.now = at(1, 0, 0);
        return create(LocalTime.of(6, 0), LocalTime.of(19, 0));
    }

    private TransportHours create(LocalTime start, LocalTime end) {
        return new TransportHours(EnumSet.complementOf(EnumSet.of(DayOfWeek.SUNDAY)), start, end, Duration.ofMinutes(10), clock);
    }

    private boolean activeAt(TransportHours hours, int day, int hour, int minute) {
        clock.now = at(day, hour, minute);
        return hours.isActive();
    }

    private static Instant at(int day, int hour, int minute) {
        return ZonedDateTime.of(2027, 1, day, hour, minute, 0, 0, INDIA).toInstant();
    }

    private static final class MovableClock extends Clock {
        private Instant now = Instant.EPOCH;

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
