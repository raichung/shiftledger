package com.raichung.shiftledger.parse;

import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static com.raichung.shiftledger.parse.ParseLimiter.Result.DAILY_LIMIT;
import static com.raichung.shiftledger.parse.ParseLimiter.Result.OK;
import static com.raichung.shiftledger.parse.ParseLimiter.Result.USER_LIMIT;
import static org.assertj.core.api.Assertions.assertThat;

// small limits and a clock we can move, so no waiting around
class ParseLimiterTest {

    // 10am in Adelaide
    private final MovableClock clock = new MovableClock(Instant.parse("2026-12-21T23:30:00Z"));

    @Test
    void userIsStoppedAfterTheirHourlyLimit() {
        ParseLimiter limiter = new ParseLimiter(clock, 2, 100);

        assertThat(limiter.tryAcquire(1L)).isEqualTo(OK);
        assertThat(limiter.tryAcquire(1L)).isEqualTo(OK);
        assertThat(limiter.tryAcquire(1L)).isEqualTo(USER_LIMIT);

        // someone else is not affected
        assertThat(limiter.tryAcquire(2L)).isEqualTo(OK);
    }

    @Test
    void userCanGoAgainAfterAnHour() {
        ParseLimiter limiter = new ParseLimiter(clock, 1, 100);
        limiter.tryAcquire(1L);

        clock.move(Duration.ofMinutes(61));

        assertThat(limiter.tryAcquire(1L)).isEqualTo(OK);
    }

    @Test
    void newAccountsDoNotGetAroundTheDailyLimit() {
        ParseLimiter limiter = new ParseLimiter(clock, 20, 3);

        // three different "demo accounts"
        assertThat(limiter.tryAcquire(1L)).isEqualTo(OK);
        assertThat(limiter.tryAcquire(2L)).isEqualTo(OK);
        assertThat(limiter.tryAcquire(3L)).isEqualTo(OK);

        // a fourth brand new account is still stopped
        assertThat(limiter.tryAcquire(4L)).isEqualTo(DAILY_LIMIT);
    }

    @Test
    void dailyLimitResetsAtMidnightInAdelaide() {
        ParseLimiter limiter = new ParseLimiter(clock, 20, 1);
        limiter.tryAcquire(1L);
        assertThat(limiter.tryAcquire(2L)).isEqualTo(DAILY_LIMIT);

        // 10am -> 12:30am the next day in Adelaide
        clock.move(Duration.ofMinutes(14 * 60 + 30));

        assertThat(limiter.tryAcquire(2L)).isEqualTo(OK);
    }

    // a clock that only moves when the test says so
    private static final class MovableClock extends Clock {
        private Instant now;

        MovableClock(Instant start) {
            this.now = start;
        }

        void move(Duration d) {
            now = now.plus(d);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("Australia/Adelaide");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
