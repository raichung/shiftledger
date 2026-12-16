package com.raichung.shiftledger.parse;

import com.raichung.shiftledger.TestcontainersConfiguration;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// the eval: real sentences sent to the real model, checked against the answer we expect.
// costs a fraction of a cent per run, so it only runs when ANTHROPIC_API_KEY is set (never in ci)
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
class ShiftReaderEvalTest {

    // wednesday, so "saturday" and "monday" have one right answer
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);
    private static final List<String> JOBS = List.of("Corner Cafe", "Sunrise Aged Care", "Woolworths");

    @Autowired
    ShiftReader reader;

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            worked 5 to 11 at the cafe saturday, 30 min break   | Corner Cafe       | 2026-12-12 | 17:00 | 23:00 | 30
            woolies 9am-3pm today                               | Woolworths        | 2026-12-16 | 09:00 | 15:00 | 0
            night shift at sunrise yesterday 10pm to 6am        | Sunrise Aged Care | 2026-12-15 | 22:00 | 06:00 | 0
            I'm working at the cafe next monday 7 till 3        | Corner Cafe       | 2026-12-21 | 07:00 | 15:00 | 0
            did a shift on 3 dec from 1:30 to 6pm, no break     | ""                | 2026-12-03 | 13:30 | 18:00 | 0
            worked at mcdonalds 4-8pm tuesday                   | ""                | 2026-12-15 | 16:00 | 20:00 | 0
            """)
    void readsTheShift(String text, String job, String date, String start, String end, int breakMinutes) {
        AiShift ai = reader.read(text, JOBS, TODAY);

        assertThat(ai.employerName()).isEqualTo(job);
        assertThat(ai.date()).isEqualTo(date);
        assertThat(ai.startTime()).isEqualTo(start);
        assertThat(ai.endTime()).isEqualTo(end);
        assertThat(ai.breakMinutes()).isEqualTo(breakMinutes);

        // no job means the model should say what's missing
        if (job.isEmpty()) {
            assertThat(ai.problem()).isNotBlank();
        }
    }
}
