package com.raichung.shiftledger.parse;

import com.raichung.shiftledger.common.AppTime;
import com.raichung.shiftledger.common.CurrentUser;
import com.raichung.shiftledger.job.Job;
import com.raichung.shiftledger.job.JobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

@Service
public class ShiftParseService {

    private static final Logger log = LoggerFactory.getLogger(ShiftParseService.class);

    // the only free text the ai sends back, kept short so it can't be used as a free chatbot
    static final int MAX_NOTE = 100;
    static final int MAX_PROBLEM = 120;

    private final ShiftReader reader;
    private final JobRepository jobs;
    private final CurrentUser currentUser;
    private final ParseLimiter limiter;

    public ShiftParseService(ShiftReader reader, JobRepository jobs, CurrentUser currentUser, ParseLimiter limiter) {
        this.reader = reader;
        this.jobs = jobs;
        this.currentUser = currentUser;
        this.limiter = limiter;
    }

    // no @Transactional on purpose: the ai call takes a second or two
    // and we don't want to hold a database connection while we wait
    public ShiftDraft parse(ParseShiftRequest req) {
        Long userId = currentUser.id();

        switch (limiter.tryAcquire(userId)) {
            case USER_LIMIT -> throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many tries this hour, please use the form for now");
            case DAILY_LIMIT -> throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "The AI helper has hit today's limit, please use the form");
            case OK -> { }
        }

        List<Job> myJobs = jobs.findAllByUserIdOrderByEmployerNameAsc(userId);
        if (myJobs.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add a job first");
        }

        AiShift ai;
        try {
            List<String> names = myJobs.stream().map(Job::getEmployerName).toList();
            ai = reader.read(req.text(), names, LocalDate.now(AppTime.ZONE));
        } catch (RuntimeException e) {
            // no key, network down, model gave up... the normal form still works
            log.warn("shift reader failed", e);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Couldn't read that right now, please use the form");
        }

        return toDraft(ai, myJobs);
    }

    // never trust the ai output, check every field ourselves
    static ShiftDraft toDraft(AiShift ai, List<Job> myJobs) {
        List<String> problems = new ArrayList<>();
        String aiProblem = shorten(ai.problem(), MAX_PROBLEM);
        if (aiProblem != null) {
            problems.add(aiProblem);
        }

        // the job has to be one of the user's own jobs
        Job job = findJob(ai.employerName(), myJobs);
        if (job == null) {
            problems.add("Pick which job this was for");
        }

        LocalDate date = parseOrNull(ai.date(), LocalDate::parse);
        LocalTime start = parseOrNull(ai.startTime(), LocalTime::parse);
        LocalTime end = parseOrNull(ai.endTime(), LocalTime::parse);

        OffsetDateTime startAt = null;
        OffsetDateTime endAt = null;
        if (date == null || start == null || end == null) {
            problems.add("Check the date and times");
        } else if (start.equals(end)) {
            problems.add("Start and end times are the same");
        } else {
            startAt = date.atTime(start).atZone(AppTime.ZONE).toOffsetDateTime();
            // ends before it starts, so it goes past midnight (like 10pm to 6am)
            LocalDate endDate = end.isAfter(start) ? date : date.plusDays(1);
            endAt = endDate.atTime(end).atZone(AppTime.ZONE).toOffsetDateTime();
        }

        int breakMinutes = Math.max(0, ai.breakMinutes());
        String note = shorten(ai.note(), MAX_NOTE);

        return new ShiftDraft(
                job == null ? null : job.getId(),
                job == null ? null : job.getEmployerName(),
                startAt, endAt, breakMinutes, note, problems);
    }

    // blank -> null, long -> cut to max characters with "..." on the end
    static String shorten(String text, int max) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String t = text.trim();
        return t.length() <= max ? t : t.substring(0, max - 3).trim() + "...";
    }

    private static Job findJob(String name, List<Job> myJobs) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return myJobs.stream()
                .filter(j -> j.getEmployerName().equalsIgnoreCase(name.trim()))
                .findFirst()
                .orElse(null);
    }

    // "17:00" -> 17:00, rubbish -> null
    private static <T> T parseOrNull(String value, Function<String, T> parser) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return parser.apply(value.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
