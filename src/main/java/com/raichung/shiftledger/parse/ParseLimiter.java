package com.raichung.shiftledger.parse;

import org.springframework.stereotype.Component;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// stops one user from burning through the ai budget.
// kept in memory, which is fine while the app runs on one server
@Component
public class ParseLimiter {

    static final int MAX_PER_HOUR = 20;

    private final Map<Long, Deque<Instant>> recent = new ConcurrentHashMap<>();

    // true if this user can make another call right now
    public boolean tryAcquire(Long userId) {
        Instant now = Instant.now();
        Instant hourAgo = now.minus(Duration.ofHours(1));
        Deque<Instant> times = recent.computeIfAbsent(userId, id -> new ArrayDeque<>());

        synchronized (times) {
            // forget calls older than an hour
            while (!times.isEmpty() && times.peekFirst().isBefore(hourAgo)) {
                times.pollFirst();
            }
            if (times.size() >= MAX_PER_HOUR) {
                return false;
            }
            times.addLast(now);
            return true;
        }
    }
}
