package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencyPublicHolidaysTest {

    @Test
    void fixedHolidaysAreFound() {
        for (LocalDate d : new LocalDate[] { LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 21), LocalDate.of(2026, 4, 27), LocalDate.of(2026, 5, 1),
                LocalDate.of(2026, 6, 16), LocalDate.of(2026, 9, 24), LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 26) }) {
            assertThat(RecAgencyPublicHolidays.isHoliday(d)).as(d.toString()).isTrue();
        }
    }

    @Test
    void goodFridayAndFamilyDayFollowEaster() {
        assertThat(RecAgencyPublicHolidays.easterSunday(2026)).isEqualTo(LocalDate.of(2026, 4, 5));
        assertThat(RecAgencyPublicHolidays.easterSunday(2027)).isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(RecAgencyPublicHolidays.easterSunday(2025)).isEqualTo(LocalDate.of(2025, 4, 20));
        assertThat(RecAgencyPublicHolidays.isHoliday(LocalDate.of(2026, 4, 3))).isTrue();
        assertThat(RecAgencyPublicHolidays.isHoliday(LocalDate.of(2026, 4, 6))).isTrue();
        assertThat(RecAgencyPublicHolidays.isHoliday(LocalDate.of(2027, 3, 26))).isTrue();
        assertThat(RecAgencyPublicHolidays.isHoliday(LocalDate.of(2027, 3, 29))).isTrue();
    }

    @Test
    void aHolidayOnASundayMovesToTheMonday() {
        // 9 August 2026 is a Sunday
        assertThat(RecAgencyPublicHolidays.isHoliday(LocalDate.of(2026, 8, 9))).isTrue();
        assertThat(RecAgencyPublicHolidays.isHoliday(LocalDate.of(2026, 8, 10))).isTrue();
        // 26 December 2027 is a Sunday
        assertThat(RecAgencyPublicHolidays.isHoliday(LocalDate.of(2027, 12, 27))).isTrue();
    }

    @Test
    void anOrdinaryDayIsNot() {
        assertThat(RecAgencyPublicHolidays.isHoliday(LocalDate.of(2026, 12, 3))).isFalse();
        assertThat(RecAgencyPublicHolidays.isHoliday(LocalDate.of(2026, 8, 11))).isFalse();
    }
}
