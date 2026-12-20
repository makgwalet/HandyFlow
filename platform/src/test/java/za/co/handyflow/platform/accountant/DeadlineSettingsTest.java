package za.co.handyflow.platform.accountant;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.DeadlineRules;
import za.co.handyflow.platform.accountant.application.internal.DeadlineRules.Due;
import za.co.handyflow.platform.accountant.application.internal.DeadlineRules.Profile;
import za.co.handyflow.platform.accountant.application.internal.DeadlineSettings;
import za.co.handyflow.platform.accountant.application.internal.TaxRuleRules;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DeadlineSettingsTest {

    private static final Set<LocalDate> NO_HOLIDAYS = Set.of();
    private static final Profile VAT_C_PAYE = new Profile("PTY_LTD", "C", 2, true, false);

    private static DeadlineSettings ok(String text) {
        var r = DeadlineSettings.parse(text);
        if (r.problem() != null) throw new AssertionError(r.problem());
        return r.settings();
    }

    private static Due find(List<Due> l, String type, Integer month) {
        return l.stream().filter(d -> d.type().equals(type) && java.util.Objects.equals(d.periodMonth(), month)).findFirst().orElseThrow();
    }

    @Test void parsesSettingsAndIgnoresCommentsAndBlanks() {
        DeadlineSettings s = ok("# note\n\nemp201Day = 10\nvatDue = day_25\nemp501Annual = 06-01\n");
        assertEquals(10, s.emp201Day());
        assertEquals(DeadlineSettings.DAY_25, s.vatDue());
        assertEquals(MonthDay.of(6, 1), s.emp501Annual());
        assertEquals(MonthDay.of(10, 31), s.emp501Interim()); // left out: default
    }

    @Test void rejectsFreeTextAndBadValues() {
        assertNotNull(DeadlineSettings.parse("VAT is due on the 25th").problem());
        assertNotNull(DeadlineSettings.parse("emp201Day = 0").problem());
        assertNotNull(DeadlineSettings.parse("emp201Day = 31").problem());
        assertNotNull(DeadlineSettings.parse("emp201Day = seven").problem());
        assertNotNull(DeadlineSettings.parse("vatDue = TUESDAY").problem());
        assertNotNull(DeadlineSettings.parse("emp501Annual = 13-40").problem());
        assertNotNull(DeadlineSettings.parse("emp501Annual = 5-31").problem());
        assertNotNull(DeadlineSettings.parse("colour = red").problem());
        assertNotNull(DeadlineSettings.parse("emp201Day = 7\nemp201Day = 8").problem());
        assertNotNull(DeadlineSettings.parse("# only a comment").problem());
    }

    @Test void deadlinesProposalIsCheckedButVatInvoiceIsNot() {
        LocalDate d = LocalDate.of(2027, 3, 1);
        assertNotNull(TaxRuleRules.proposeProblem("DEADLINES", d, "s", "free text"));
        assertNull(TaxRuleRules.proposeProblem("DEADLINES", d, "s", "emp201Day = 7"));
        assertNull(TaxRuleRules.proposeProblem("VAT_INVOICE", d, "s", "free text"));
    }

    @Test void defaultsKeepTheCurrentDates() {
        List<Due> l = DeadlineRules.forClient(VAT_C_PAYE, 2027, NO_HOLIDAYS::contains, Map.of(), DeadlineSettings.DEFAULT);
        assertEquals(LocalDate.of(2027, 2, 26), find(l, "VAT201", 1).adjusted()); // 28 Feb 2027 is a Sunday: Friday before
        assertEquals(LocalDate.of(2027, 2, 5), find(l, "EMP201", 1).adjusted());  // 7 Feb 2027 is a Sunday: Friday before
        assertEquals(LocalDate.of(2027, 5, 31), find(l, "EMP501", null).adjusted());
    }

    @Test void vatOn25thEmp201AndEmp501FollowTheSettings() {
        DeadlineSettings s = ok("vatDue = DAY_25\nemp201Day = 10\nemp501Annual = 05-30");
        List<Due> l = DeadlineRules.forClient(VAT_C_PAYE, 2027, NO_HOLIDAYS::contains, Map.of(), s);
        assertEquals(LocalDate.of(2027, 2, 25), find(l, "VAT201", 1).adjusted());   // Thursday
        assertEquals(LocalDate.of(2027, 3, 25), find(l, "VAT201", 2).adjusted());
        assertEquals(LocalDate.of(2027, 2, 10), find(l, "EMP201", 1).adjusted());   // Wednesday
        assertEquals(LocalDate.of(2027, 5, 28), find(l, "EMP501", null).adjusted()); // 30 May is a Sunday
    }

    @Test void a25thOnAWeekendMovesBack() {
        DeadlineSettings s = ok("vatDue = DAY_25");
        List<Due> l = DeadlineRules.forClient(new Profile("PTY_LTD", "C", 2, false, false), 2027, NO_HOLIDAYS::contains, Map.of(), s);
        assertEquals(LocalDate.of(2027, 4, 23), find(l, "VAT201", 3).adjusted()); // 25 Apr 2027 is a Sunday
    }

    @Test void itr12ClosingDatesFromTheRuleSetFillAYearTheTableDoesNotHave() {
        DeadlineSettings s = ok("itr12NonProv.2027 = 2027-10-20\nitr12Prov.2027 = 2028-01-23\nitr12T.2027 = 2028-01-24");
        Profile person = new Profile("INDIVIDUAL", null, 2, false, false);
        Profile prov = new Profile("INDIVIDUAL", null, 2, false, true);
        Profile trust = new Profile("TRUST", null, 2, false, false);
        assertEquals(LocalDate.of(2027, 10, 20), find(DeadlineRules.forClient(person, 2027, NO_HOLIDAYS::contains, Map.of(), s), "ITR12", null).adjusted());
        assertEquals(LocalDate.of(2028, 1, 23), find(DeadlineRules.forClient(prov, 2027, NO_HOLIDAYS::contains, Map.of(), s), "ITR12", null).adjusted());
        assertEquals(LocalDate.of(2028, 1, 24), find(DeadlineRules.forClient(trust, 2027, NO_HOLIDAYS::contains, Map.of(), s), "ITR12T", null).adjusted());
        // another year is untouched: still no date, so no deadline is invented
        assertTrue(DeadlineRules.forClient(person, 2028, NO_HOLIDAYS::contains, Map.of(), s).stream().noneMatch(d -> d.type().equals("ITR12")));
    }

    @Test void ruleSetDateWinsOverTheTable() {
        DeadlineSettings s = ok("itr12NonProv.2026 = 2026-10-25");
        Profile person = new Profile("INDIVIDUAL", null, 2, false, false);
        Map<String, LocalDate> table = Map.of("ITR12_NONPROV", LocalDate.of(2026, 10, 23));
        assertEquals(LocalDate.of(2026, 10, 25), find(DeadlineRules.forClient(person, 2026, NO_HOLIDAYS::contains, table, s), "ITR12", null).adjusted());
    }

    @Test void badItr12SettingsAreRejected() {
        assertNotNull(DeadlineSettings.parse("itr12NonProv.2027 = 23 October").problem());
        assertNotNull(DeadlineSettings.parse("itr12NonProv.2027 = 2019-10-23").problem());
        assertNotNull(DeadlineSettings.parse("itr12NonProv.27 = 2027-10-23").problem());
        assertNotNull(DeadlineSettings.parse("itr12Other.2027 = 2027-10-23").problem());
    }
}
