package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.AlertRules;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AlertRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    private static List<AlertRules.Alert> eval(LocalDate issued, LocalDate assembled, LocalDate retain) {
        return AlertRules.evaluate("ENG-1", "Audit", issued, assembled, retain, TODAY);
    }

    @Test void noReportMeansNoAssemblyAlert() { assertTrue(eval(null, null, null).isEmpty()); }
    @Test void farFromDueIsQuiet() { assertTrue(eval(TODAY.minusDays(10), null, null).isEmpty()); }
    @Test void dueSoonInsideTheWindow() {
        List<AlertRules.Alert> a = eval(TODAY.minusDays(50), null, null); // due in 10 days
        assertEquals(1, a.size());
        assertEquals("ASSEMBLY_DUE_SOON", a.get(0).kind());
    }
    @Test void overdueOnceThePeriodHasPassed() {
        List<AlertRules.Alert> a = eval(TODAY.minusDays(75), null, null);
        assertEquals("ASSEMBLY_OVERDUE", a.get(0).kind());
        assertTrue(a.get(0).text().contains("15 days ago"));
    }
    @Test void dueDayItselfIsStillDueSoon() { assertEquals("ASSEMBLY_DUE_SOON", eval(TODAY.minusDays(60), null, null).get(0).kind()); }
    @Test void assembledFilesNeverGetAnAssemblyAlert() { assertTrue(eval(TODAY.minusDays(200), TODAY.minusDays(150), null).isEmpty()); }
    @Test void retentionEndingAndPassedAreAlertsButFarOffIsNot() {
        assertTrue(eval(null, null, TODAY.plusDays(91)).isEmpty());
        assertEquals("RETENTION_ENDING", eval(null, null, TODAY.plusDays(90)).get(0).kind());
        assertTrue(eval(null, null, TODAY.minusDays(1)).get(0).text().contains("nothing is deleted automatically"));
    }
    @Test void repeatsWeeklyNotDaily() {
        assertTrue(AlertRules.due(null, TODAY));
        assertFalse(AlertRules.due(TODAY.minusDays(6), TODAY));
        assertTrue(AlertRules.due(TODAY.minusDays(7), TODAY));
    }
    @Test void digestEscapesText() {
        String h = AlertRules.digestHtml(List.of(new AlertRules.Alert("ASSEMBLY_OVERDUE", "E<1>", "A & \"B\"", "x")));
        assertTrue(h.contains("E&lt;1&gt;"));
        assertTrue(h.contains("A &amp; &quot;B&quot;"));
        assertFalse(h.contains("<1>"));
    }
}
