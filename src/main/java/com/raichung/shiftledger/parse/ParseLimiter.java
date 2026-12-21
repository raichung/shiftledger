package com.raichung.shiftledger.parse;

import com.raichung.shiftledger.common.AppTime;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Two limits so nobody can burn through the AI budget:
//   1. each user gets 20 calls an hour
//   2. everyone together gets 500 calls a day (Adelaide time), so making
//      lots of demo accounts doesn't get around limit 1
// kept in memory, which is fine while the app runs on one server
@Component
public class ParseLimiter {

    static final int MAX_PER_HOUR = 20;
    static final int MAX_PER_DAY = 500;

    public enum Result { OK, USER_LIMIT, DAILY_LIMIT }

    private final Clock clock;
    private final int maxPerHour;
    private final int maxPerDay;

    private final Map<Long, Deque<Instant>> recent = new ConcurrentHashMap<>();
    private LocalDate today;
    private int usedToday;

    // spring uses this one
    public ParseLimiter() {
        this(Clock.system(AppTime.ZONE), MAX_PER_HOUR, MAX_PER_DAY);
    }

    // tests use this one, with a fake clock and small limits
    ParseLimiter(Clock clock, int maxPerHour, int maxPerDay) {
        this.clock = clock;
        this.maxPerHour = maxPerHour;
        this.maxPerDay = maxPerDay;
    }

    // checks both limits, and counts the call only if both say yes
    public synchronized Result tryAcquire(Long userId) {
        Instant now = clock.instant();

        // forget this user's calls older than an hour
        Deque<Instant> times = recent.computeIfAbsent(userId, id -> new ArrayDeque<>());
        Instant hourAgo = now.minus(Duration.ofHours(1));
        while (!times.isEmpty() && times.peekFirst().isBefore(hourAgo)) {
            times.pollFirst();
        }
        if (times.size() >= maxPerHour) {
            return Result.USER_LIMIT;
        }

        // new day in Adelaide, start counting again
        LocalDate date = LocalDate.ofInstant(now, AppTime.ZONE);
        if (!date.equals(today)) {
            today = date;
            usedToday = 0;
        }
        if (usedToday >= maxPerDay) {
            return Result.DAILY_LIMIT;
        }

        times.addLast(now);
        usedToday++;
        return Result.OK;
    }
}
