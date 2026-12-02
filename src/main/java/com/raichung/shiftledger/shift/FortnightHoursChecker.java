package com.raichung.shiftledger.shift;

import com.raichung.shiftledger.common.AppTime;
import org.springframework.stereotype.Component;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Component
public class FortnightHoursChecker {

    static final int LIMIT_HOURS = 48;
    static final long LIMIT_MINUTES = LIMIT_HOURS * 60;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    private final ShiftRepository shifts;

    public FortnightHoursChecker(ShiftRepository shifts) {
        this.shifts = shifts;
    }

    // a visa fortnight is 14 days starting on a monday, so every date sits inside two of them:
    // the one that started last week's monday and the one starting this week's monday
    static List<LocalDate> fortnightStartsFor(LocalDate date) {
        LocalDate thisMonday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return List.of(thisMonday.minusWeeks(1), thisMonday);
    }

    // both fortnights around a date with hours used and hours left, for the dashboard
    public List<FortnightHours> hoursAround(Long userId, LocalDate date) {
        return fortnightStartsFor(date).stream()
                .map(start -> summarise(start, minutesIn(userId, start)))
                .toList();
    }

    public List<String> warningsFor(Long userId, Instant shiftStart) {
        LocalDate shiftDate = shiftStart.atZone(AppTime.ZONE).toLocalDate();
        List<String> warnings = new ArrayList<>();

        for (LocalDate start : fortnightStartsFor(shiftDate)) {
            long minutes = minutesIn(userId, start);
            if (minutes > LIMIT_MINUTES) {
                warnings.add(String.format(Locale.ENGLISH,
                        "%.1f hours booked in the fortnight starting %s. The student visa limit is 48 hours during study periods.",
                        minutes / 60.0, DAY.format(start)));
            }
        }
        return warnings;
    }

    // worked minutes (breaks taken off) for shifts that start inside the fortnight
    private long minutesIn(Long userId, LocalDate fortnightStart) {
        Instant from = fortnightStart.atStartOfDay(AppTime.ZONE).toInstant();
        Instant to = fortnightStart.plusWeeks(2).atStartOfDay(AppTime.ZONE).toInstant();

        return shifts.findAllStartingBetween(userId, from, to).stream()
                .mapToLong(Shift::workedMinutes)
                .sum();
    }

    static FortnightHours summarise(LocalDate start, long minutes) {
        long left = Math.max(0, LIMIT_MINUTES - minutes);
        return new FortnightHours(start, start.plusDays(13), toHours(minutes), toHours(left),
                LIMIT_HOURS, minutes > LIMIT_MINUTES);
    }

    // 1890 minutes -> 31.5
    private static double toHours(long minutes) {
        return Math.round(minutes / 60.0 * 100) / 100.0;
    }
}
