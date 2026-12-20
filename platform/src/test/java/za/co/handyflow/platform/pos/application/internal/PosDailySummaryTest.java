package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PosDailySummaryTest {
    private static BigDecimal b(String s) { return new BigDecimal(s); }

    private PosDailySummary.Day day(int sales, int refunds, int voids, int open) {
        return new PosDailySummary.Day(LocalDate.of(2026, 12, 20), "A&B", sales, b("345"), b("45"), b("5"),
                List.of(new PosDailySummary.Tender("CARD", 2, b("300"))), refunds, b("10"), voids, b("0"), open, 2, b("-30"));
    }

    @Test
    void theEmailShowsTakingsOpenShiftsAndShortages() {
        String h = PosDailySummary.html(day(3, 1, 0, 1));
        assertThat(h).contains("A&amp;B").contains("Card (2)").contains("still open").contains("short by");
    }

    @Test
    void aQuietDayIsNotSent() {
        assertThat(PosDailySummary.worthSending(day(0, 0, 0, 0))).isFalse();
        assertThat(PosDailySummary.worthSending(day(0, 0, 0, 1))).isTrue();
        assertThat(PosDailySummary.worthSending(day(1, 0, 0, 0))).isTrue();
        assertThat(PosDailySummary.worthSending(day(0, 0, 1, 0))).isTrue();
    }

    @Test
    void theSubjectNamesTheBusinessAndTheDay() {
        assertThat(PosDailySummary.subject(day(1, 0, 0, 0))).startsWith("A&B: Daily takings");
    }
}
