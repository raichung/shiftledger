package com.raichung.shiftledger.shift;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.assertj.core.api.Assertions.assertThat;

class FortnightHoursCheckerTest {

    @Test
    void saturdaySitsInTwoFortnights() {
        // saturday 7 nov 2026 is in the fortnights starting mon 26 oct and mon 2 nov
        assertThat(FortnightHoursChecker.fortnightStartsFor(LocalDate.of(2026, 11, 7)))
                .containsExactly(LocalDate.of(2026, 10, 26), LocalDate.of(2026, 11, 2));
    }

    @Test
    void mondayStartsANewFortnight() {
        // monday 9 nov 2026 is in the fortnights starting mon 2 nov and mon 9 nov
        assertThat(FortnightHoursChecker.fortnightStartsFor(LocalDate.of(2026, 11, 9)))
                .containsExactly(LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 9));
    }

    @Test
    void hoursLeftAndOverLimit() {
        LocalDate monday = LocalDate.of(2026, 11, 30);

        // 31.5 hours worked leaves 16.5
        FortnightHours under = FortnightHoursChecker.summarise(monday, 1890);
        assertThat(under.end()).isEqualTo(LocalDate.of(2026, 12, 13));
        assertThat(under.hoursWorked()).isEqualTo(31.5);
        assertThat(under.hoursLeft()).isEqualTo(16.5);
        assertThat(under.overLimit()).isFalse();

        // 50 hours is over, nothing left
        FortnightHours over = FortnightHoursChecker.summarise(monday, 3000);
        assertThat(over.hoursLeft()).isZero();
        assertThat(over.overLimit()).isTrue();
    }
}
