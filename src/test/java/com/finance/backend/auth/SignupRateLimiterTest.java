package com.finance.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class SignupRateLimiterTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-11T10:00:00Z"));
    private final SignupRateLimiter limiter = new SignupRateLimiter(3, clock);

    @Test
    void allowsUpToTheLimitPerIp() {
        assertThat(limiter.tryAcquire("1.1.1.1")).isEmpty();
        assertThat(limiter.tryAcquire("1.1.1.1")).isEmpty();
        assertThat(limiter.tryAcquire("1.1.1.1")).isEmpty();
        assertThat(limiter.tryAcquire("1.1.1.1")).contains(Duration.ofHours(1));
        assertThat(limiter.tryAcquire("2.2.2.2")).isEmpty();
    }

    @Test
    void theWindowRollsOneHourAfterEachAttempt() {
        limiter.tryAcquire("ip");
        clock.advance(Duration.ofMinutes(20));
        limiter.tryAcquire("ip");
        limiter.tryAcquire("ip");

        clock.advance(Duration.ofMinutes(30));
        assertThat(limiter.tryAcquire("ip")).contains(Duration.ofMinutes(10));

        // The first attempt is now an hour old and no longer counts; the next to expire is the one at +20 min.
        clock.advance(Duration.ofMinutes(10));
        assertThat(limiter.tryAcquire("ip")).isEmpty();
        assertThat(limiter.tryAcquire("ip")).contains(Duration.ofMinutes(20));
    }

    @Test
    void refusedAttemptsDontExtendTheWait() {
        for (int i = 0; i < 3; i++) limiter.tryAcquire("ip");
        for (int i = 0; i < 10; i++) limiter.tryAcquire("ip");

        clock.advance(Duration.ofHours(1));
        assertThat(limiter.tryAcquire("ip")).isEmpty();
    }

    @Test
    void forgetsIpsWhoseAttemptsHaveExpired() {
        for (int i = 0; i < 1_500; i++) limiter.tryAcquire("ip-" + i);
        clock.advance(Duration.ofHours(2));
        limiter.tryAcquire("new");

        assertThat(limiter.trackedIps()).isEqualTo(1);
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }
}
