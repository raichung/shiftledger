package com.raichung.shiftledger.parse;

import com.raichung.shiftledger.job.Job;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// checks our own safety net around the ai, no ai call needed
class ShiftParseServiceTest {

    private final List<Job> myJobs = List.of(job("Corner Cafe"), job("Woolworths"));

    @Test
    void goodAnswerBecomesADraft() {
        AiShift ai = new AiShift("Corner Cafe", "2026-12-12", "17:00", "23:00", 30, "", "");

        ShiftDraft draft = ShiftParseService.toDraft(ai, myJobs);

        assertThat(draft.employerName()).isEqualTo("Corner Cafe");
        assertThat(draft.startTime()).isEqualTo(OffsetDateTime.parse("2026-12-12T17:00+10:30"));
        assertThat(draft.endTime()).isEqualTo(OffsetDateTime.parse("2026-12-12T23:00+10:30"));
        assertThat(draft.breakMinutes()).isEqualTo(30);
        assertThat(draft.note()).isNull();
        assertThat(draft.problems()).isEmpty();
    }

    @Test
    void nightShiftEndsNextDay() {
        AiShift ai = new AiShift("Woolworths", "2026-12-15", "22:00", "06:00", 0, "", "");

        ShiftDraft draft = ShiftParseService.toDraft(ai, myJobs);

        assertThat(draft.endTime()).isEqualTo(OffsetDateTime.parse("2026-12-16T06:00+10:30"));
        assertThat(draft.problems()).isEmpty();
    }

    @Test
    void jobThatIsNotMineIsDropped() {
        AiShift ai = new AiShift("McDonalds", "2026-12-15", "16:00", "20:00", 0, "", "");

        ShiftDraft draft = ShiftParseService.toDraft(ai, myJobs);

        assertThat(draft.jobId()).isNull();
        assertThat(draft.employerName()).isNull();
        assertThat(draft.problems()).contains("Pick which job this was for");
    }

    @Test
    void badTimeIsFlaggedNotGuessed() {
        AiShift ai = new AiShift("Corner Cafe", "2026-12-12", "5pm", "23:00", 0, "", "");

        ShiftDraft draft = ShiftParseService.toDraft(ai, myJobs);

        assertThat(draft.startTime()).isNull();
        assertThat(draft.problems()).contains("Check the date and times");
    }

    @Test
    void aiProblemIsPassedOn() {
        AiShift ai = new AiShift("", "2026-12-03", "13:30", "18:00", 0, "", "Which job was this for?");

        ShiftDraft draft = ShiftParseService.toDraft(ai, myJobs);

        assertThat(draft.problems()).contains("Which job was this for?", "Pick which job this was for");
    }

    @Test
    void longNoteIsCutShort() {
        String essay = "Time complexity describes how running time grows with input size. ".repeat(10);
        AiShift ai = new AiShift("Corner Cafe", "2026-12-12", "17:00", "23:00", 0, essay, essay);

        ShiftDraft draft = ShiftParseService.toDraft(ai, myJobs);

        assertThat(draft.note()).hasSizeLessThanOrEqualTo(ShiftParseService.MAX_NOTE).endsWith("...");
        assertThat(draft.problems().get(0)).hasSizeLessThanOrEqualTo(ShiftParseService.MAX_PROBLEM).endsWith("...");
    }

    private static Job job(String name) {
        return new Job(1L, name, new BigDecimal("30.50"), new BigDecimal("36.60"),
                new BigDecimal("42.70"), new BigDecimal("61.00"));
    }
}
