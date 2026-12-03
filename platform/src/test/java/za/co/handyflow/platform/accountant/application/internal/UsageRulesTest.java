package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.UsageRules.Month;
import za.co.handyflow.platform.accountant.application.internal.UsageRules.Point;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UsageRulesTest {
    private static Point p(String d, int clients, int staff, int portal, int branches, int fee, int tax, int req, int docs, long bytes) {
        return new Point(LocalDate.parse(d), clients, staff, portal, branches, fee, tax, req, docs, bytes);
    }

    @Test void emptyGivesNoMonths() { assertTrue(UsageRules.byMonth(List.of()).isEmpty()); }

    @Test void peaksForStockAndLastValueForActivity() {
        List<Month> m = UsageRules.byMonth(List.of(
                p("2026-11-03", 10, 3, 2, 1, 4, 1, 2, 100, 5_000),
                p("2026-11-20", 14, 3, 5, 2, 9, 3, 6, 140, 9_000),
                p("2026-11-25", 12, 2, 4, 2, 11, 3, 7, 130, 8_000)));
        assertEquals(1, m.size());
        Month n = m.get(0);
        assertEquals(YearMonth.of(2026, 11), n.month());
        assertEquals(3, n.days());
        assertEquals(14, n.peakActiveClients());
        assertEquals(3, n.peakStaffUsers());
        assertEquals(5, n.peakPortalUsers());
        assertEquals(2, n.branches());
        assertEquals(11, n.feeNotes());
        assertEquals(3, n.taxDocuments());
        assertEquals(7, n.docRequests());
        assertEquals(140, n.peakDocumentsStored());
        assertEquals(9_000L, n.peakStorageBytes());
    }

    @Test void monthsAreOrderedAndSeparate() {
        List<Month> m = UsageRules.byMonth(List.of(p("2026-12-01", 1, 1, 0, 0, 0, 0, 0, 0, 0), p("2026-10-31", 2, 1, 0, 0, 5, 0, 0, 0, 0), p("2026-11-15", 3, 1, 0, 0, 2, 0, 0, 0, 0)));
        assertEquals(List.of(YearMonth.of(2026, 10), YearMonth.of(2026, 11), YearMonth.of(2026, 12)), m.stream().map(Month::month).toList());
        assertEquals(5, m.get(0).feeNotes());
        assertEquals(2, m.get(1).feeNotes());
    }

    @Test void unorderedInputStillUsesLatestDayForActivity() {
        List<Month> m = UsageRules.byMonth(List.of(p("2026-11-20", 1, 1, 0, 0, 9, 0, 0, 0, 0), p("2026-11-02", 1, 1, 0, 0, 3, 0, 0, 0, 0)));
        assertEquals(9, m.get(0).feeNotes());
    }

    @Test void bytesText() {
        assertEquals("0 B", UsageRules.bytesText(0));
        assertEquals("999 B", UsageRules.bytesText(999));
        assertEquals("12.4 MB", UsageRules.bytesText(12_400_000));
        assertEquals("3.20 GB", UsageRules.bytesText(3_200_000_000L));
        assertEquals("150 KB", UsageRules.bytesText(150_000));
    }
}
