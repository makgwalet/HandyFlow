package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.CustomMonitoringRules;
import za.co.handyflow.platform.internalaudit.application.internal.CustomMonitoringRules.Rule;
import za.co.handyflow.platform.internalaudit.application.internal.MonitoringRules.BankIn;
import za.co.handyflow.platform.internalaudit.application.internal.MonitoringRules.Candidate;
import za.co.handyflow.platform.internalaudit.application.internal.MonitoringRules.JournalIn;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CustomMonitoringRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static Rule rule(String source, String min, String max, String text, boolean weekend, boolean manual) {
        return new Rule(UUID.randomUUID(), "My rule", source, min == null ? null : d(min), max == null ? null : d(max), text, weekend, manual, "MEDIUM");
    }
    // 2027-02-06 is a Saturday, 2027-02-08 a Monday (posted at noon Johannesburg time).
    private static final Instant SAT = Instant.parse("2027-02-06T10:00:00Z"), MON = Instant.parse("2027-02-08T10:00:00Z");
    private static JournalIn journal(String total, String desc, Instant posted, String type) {
        return new JournalIn(UUID.randomUUID(), "J1", "POSTED", LocalDate.of(2027, 2, 5), posted, desc, null, type, null, d(total), UUID.randomUUID(), UUID.randomUUID(), null);
    }
    private static BankIn pay(String amount, String desc, LocalDate date) { return new BankIn(UUID.randomUUID(), UUID.randomUUID(), date, "DEBIT", d(amount), desc, null); }

    @Test
    void aRuleNeedsAtLeastOneConditionAndSensibleValues() {
        assertNotNull(CustomMonitoringRules.problem("Big", "JOURNAL", null, null, null, false, false, "LOW"));
        assertNull(CustomMonitoringRules.problem("Big payments", "BANK_PAYMENT", d("1000"), null, null, false, false, "LOW"));
        assertNull(CustomMonitoringRules.problem("Weekend", "JOURNAL", null, null, null, true, false, "HIGH"));
        assertNotNull(CustomMonitoringRules.problem("ab", "JOURNAL", d("1"), null, null, false, false, "LOW"));
        assertNotNull(CustomMonitoringRules.problem("Range", "JOURNAL", d("500"), d("100"), null, false, false, "LOW"));
        assertNotNull(CustomMonitoringRules.problem("Zero", "JOURNAL", d("0"), null, null, false, false, "LOW"));
        assertNotNull(CustomMonitoringRules.problem("Manual", "BANK_PAYMENT", d("1"), null, null, false, true, "LOW"));
        assertNotNull(CustomMonitoringRules.problem("Sev", "JOURNAL", d("1"), null, null, false, false, "SEVERE"));
        assertNotNull(CustomMonitoringRules.problem("Src", "PAYROLL", d("1"), null, null, false, false, "LOW"));
        assertNotNull(CustomMonitoringRules.problem("Text", "JOURNAL", null, null, "x", false, false, "LOW"));
    }

    @Test
    void journalAmountAndTextConditionsAreCombined() {
        Rule r = rule("JOURNAL", "10000", null, "loan", false, false);
        List<Candidate> hit = CustomMonitoringRules.evaluate(r, List.of(journal("25000", "Director LOAN repayment", MON, "MANUAL"), journal("5000", "loan", MON, "MANUAL"), journal("25000", "rent", MON, "MANUAL")), List.of());
        assertEquals(1, hit.size());
        assertEquals(CustomMonitoringRules.code(r.id()), hit.get(0).rule());
        assertEquals("MEDIUM", hit.get(0).severity());
        assertTrue(hit.get(0).summary().startsWith("My rule: journal J1 for R25000.00"));
        assertTrue(hit.get(0).detail().contains("amount of at least R10000.00") && hit.get(0).detail().contains("\"loan\""));
    }

    @Test
    void weekendAndManualOnlyConditions() {
        Rule weekend = rule("JOURNAL", "1", null, null, true, false);
        assertEquals(1, CustomMonitoringRules.evaluate(weekend, List.of(journal("100", "a", SAT, "MANUAL"), journal("100", "b", MON, "MANUAL")), List.of()).size());
        Rule manual = rule("JOURNAL", "1", null, null, false, true);
        assertEquals(1, CustomMonitoringRules.evaluate(manual, List.of(journal("100", "a", MON, "MANUAL"), journal("100", "b", MON, "SYSTEM")), List.of()).size());
    }

    @Test
    void bankPaymentsAreRuleChecked() {
        Rule r = rule("BANK_PAYMENT", null, "5000", "cash", false, false);
        List<BankIn> bank = List.of(pay("3000", "CASH withdrawal", LocalDate.of(2027, 2, 8)), pay("9000", "cash", LocalDate.of(2027, 2, 8)), pay("100", "fuel", LocalDate.of(2027, 2, 8)));
        assertEquals(1, CustomMonitoringRules.evaluate(r, List.of(), bank).size());
        Rule wk = rule("BANK_PAYMENT", "1", null, null, true, false);
        assertEquals(1, CustomMonitoringRules.evaluate(wk, List.of(), List.of(pay("50", "x", LocalDate.of(2027, 2, 6)), pay("50", "y", LocalDate.of(2027, 2, 8)))).size());
    }

    @Test
    void aJournalRuleIgnoresBankAndTheOtherWayRound() {
        assertTrue(CustomMonitoringRules.evaluate(rule("JOURNAL", "1", null, null, false, false), List.of(), List.of(pay("100", "a", LocalDate.of(2027, 2, 8)))).isEmpty());
        assertTrue(CustomMonitoringRules.evaluate(rule("BANK_PAYMENT", "1", null, null, false, false), List.of(journal("100", "a", MON, "MANUAL")), List.of()).isEmpty());
    }

    @Test
    void aRuleThatMatchesEverythingIsCappedAndSaysSo() {
        List<JournalIn> many = new ArrayList<>();
        for (int i = 0; i < CustomMonitoringRules.MAX_MATCHES + 50; i++) many.add(journal("100", "a", MON, "MANUAL"));
        List<Candidate> out = CustomMonitoringRules.evaluate(rule("JOURNAL", "1", null, null, false, false), many, List.of());
        assertEquals(CustomMonitoringRules.MAX_MATCHES, out.size());
        assertTrue(out.get(0).detail().contains("250 items matched"));
    }

    @Test
    void sameItemGivesSameFingerprintSoAScanDoesNotFileItTwice() {
        Rule r = rule("JOURNAL", "1", null, null, false, false);
        JournalIn j = journal("100", "a", MON, "MANUAL");
        assertEquals(CustomMonitoringRules.evaluate(r, List.of(j), List.of()).get(0).fingerprint(), CustomMonitoringRules.evaluate(r, List.of(j), List.of()).get(0).fingerprint());
        assertTrue(CustomMonitoringRules.code(r.id()).length() <= 30);
    }

    @Test
    void aPreviewCountsEverythingButShowsOnlyAFewAndFilesNothing() {
        List<JournalIn> many = new ArrayList<>();
        for (int i = 0; i < CustomMonitoringRules.MAX_MATCHES + 50; i++) many.add(journal("100", "a", MON, "MANUAL"));
        CustomMonitoringRules.Preview p = CustomMonitoringRules.preview(rule("JOURNAL", "1", null, null, false, false), many, List.of());
        assertEquals(CustomMonitoringRules.MAX_MATCHES + 50, p.matches());
        assertEquals(CustomMonitoringRules.PREVIEW_SAMPLES, p.samples().size());
        assertTrue(p.wouldBeCapped());
        CustomMonitoringRules.Preview few = CustomMonitoringRules.preview(rule("JOURNAL", "1", null, null, false, false), List.of(journal("100", "a", MON, "MANUAL")), List.of());
        assertEquals(1, few.matches());
        assertFalse(few.wouldBeCapped());
        assertTrue(CustomMonitoringRules.preview(rule("JOURNAL", "1000000", null, null, false, false), many, List.of()).samples().isEmpty());
    }
}
