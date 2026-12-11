package com.finance.backend.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * At most N sign-up attempts per client IP in any rolling hour, to slow down scripted sign-ups and email probing.
 * Kept in memory: there is one backend, and a restart forgetting the counts is acceptable.
 */
@Component
public class SignupRateLimiter {

    private static final Duration WINDOW = Duration.ofHours(1);
    /** Above this many IPs, stale ones are swept so the map doesn't grow without bound. */
    private static final int SWEEP_ABOVE = 1_000;

    private final int limit;
    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();

    @Autowired
    public SignupRateLimiter(AuthProperties properties, Clock clock) {
        this(properties.signupsPerIpPerHour(), clock);
    }

    SignupRateLimiter(int limit, Clock clock) {
        this.limit = limit;
        this.clock = clock;
    }

    /** Counts an attempt. Empty when it is allowed, otherwise how long until the next one will be. */
    public Optional<Duration> tryAcquire(String ip) {
        Instant now = clock.instant();
        Duration[] wait = {null};
        attempts.compute(ip, (key, times) -> {
            Deque<Instant> recent = times == null ? new ArrayDeque<>() : prune(times, now);
            if (recent.size() >= limit) {
                wait[0] = Duration.between(now, recent.peekFirst().plus(WINDOW));
            } else {
                recent.addLast(now);
            }
            return recent;
        });
        if (attempts.size() > SWEEP_ABOVE) {
            attempts.keySet().forEach(key -> attempts.computeIfPresent(key, (k, times) -> {
                Deque<Instant> recent = prune(times, now);
                return recent.isEmpty() ? null : recent;
            }));
        }
        return Optional.ofNullable(wait[0]);
    }

    int trackedIps() {
        return attempts.size();
    }

    private static Deque<Instant> prune(Deque<Instant> times, Instant now) {
        Instant cutoff = now.minus(WINDOW);
        while (!times.isEmpty() && !times.peekFirst().isAfter(cutoff)) {
            times.pollFirst();
        }
        return times;
    }
}
