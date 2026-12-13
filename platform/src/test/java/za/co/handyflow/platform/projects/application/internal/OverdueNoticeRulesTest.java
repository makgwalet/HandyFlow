package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class OverdueNoticeRulesTest {
    @Test void mentionedAtOneSevenFourteenAndThirtyDaysOnly() {
        for (long d : new long[]{1, 7, 14, 30}) assertTrue(OverdueNoticeRules.shouldNotify(d), "day " + d);
        for (long d : new long[]{0, 2, 6, 8, 13, 15, 29, 31, 90, 400}) assertFalse(OverdueNoticeRules.shouldNotify(d), "day " + d);
    }

    @Test void daysOverdueCountsFromThePlannedEnd() {
        assertEquals(1, OverdueNoticeRules.daysOverdue(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 11)));
        assertEquals(0, OverdueNoticeRules.daysOverdue(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 11)));
    }
}
