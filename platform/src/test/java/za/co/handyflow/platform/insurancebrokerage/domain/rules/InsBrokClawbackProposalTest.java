package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.ClawbackProposal;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class InsBrokClawbackProposalTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final LocalDate START = LocalDate.of(2026, 1, 1), END = LocalDate.of(2027, 1, 1); // 365 days

    @Test void halfWayThroughTheTermSuggestsAboutHalf() {
        ClawbackProposal p = InsBrokRules.clawbackProposal(d("365.00"), START, END, LocalDate.of(2026, 7, 2), null);
        assertThat(p.daysLeft() == 183 && p.termDays() == 365).isTrue();
        assertThat(p.amount().compareTo(d("183.00")) == 0).isTrue();
    }
    @Test void roundsToTheCentHalfUp() {
        ClawbackProposal p = InsBrokRules.clawbackProposal(d("100.00"), START, END, END.minusDays(1), null); // 1/365 of 100 = 0.2739
        assertThat(p.amount().compareTo(d("0.27")) == 0).isTrue();
        ClawbackProposal q = InsBrokRules.clawbackProposal(d("73.00"), START, END, END.minusDays(5), null); // 5/365*73 = 1.0
        assertThat(q.amount().compareTo(d("1.00")) == 0).isTrue();
        ClawbackProposal r = InsBrokRules.clawbackProposal(d("0.73"), START, END, END.minusDays(1), null); // 0.002 -> 0.00
        assertThat(r.amount() == null).isTrue();
    }
    @Test void aHalfCentRoundsUp() {
        ClawbackProposal p = InsBrokRules.clawbackProposal(d("55.00"), START, START.plusDays(200), START.plusDays(199), null); // 1/200 of 55 = 0.275
        assertThat(p.amount().compareTo(d("0.28")) == 0).isTrue();
    }
    @Test void beforeTheTermStartsEverythingIsLeftButNoMoreThanTheTerm() {
        ClawbackProposal p = InsBrokRules.clawbackProposal(d("200.00"), START, END, START.minusDays(30), null);
        assertThat(p.daysLeft() == 365).isTrue();
        assertThat(p.amount().compareTo(d("200.00")) == 0).isTrue();
    }
    @Test void onOrAfterTheEndNothingIsLeft() {
        ClawbackProposal a = InsBrokRules.clawbackProposal(d("200.00"), START, END, END, null);
        ClawbackProposal b = InsBrokRules.clawbackProposal(d("200.00"), START, END, END.plusDays(10), null);
        assertThat(a.amount() == null && a.daysLeft() == 0).isTrue();
        assertThat(b.amount() == null && b.daysLeft() == 0).isTrue();
        assertThat(a.note()).contains("Nothing is left");
    }
    @Test void neverMoreThanWhatIsStillExpectedAfterEarlierClawbacks() {
        ClawbackProposal p = InsBrokRules.clawbackProposal(d("200.00"), START, END, START, d("150.00"));
        assertThat(p.amount().compareTo(d("50.00")) == 0).isTrue();
        ClawbackProposal q = InsBrokRules.clawbackProposal(d("200.00"), START, END, START, d("200.00"));
        assertThat(q.amount() == null).isTrue();
        ClawbackProposal r = InsBrokRules.clawbackProposal(d("200.00"), START, END, START, d("250.00"));
        assertThat(r.amount() == null).isTrue();
    }
    @Test void anUnknownOrEmptyTermGivesNoSuggestion() {
        assertThat(InsBrokRules.clawbackProposal(d("100"), null, END, START, null).amount() == null).isTrue();
        assertThat(InsBrokRules.clawbackProposal(d("100"), START, null, START, null).amount() == null).isTrue();
        assertThat(InsBrokRules.clawbackProposal(d("100"), START, END, null, null).amount() == null).isTrue();
        assertThat(InsBrokRules.clawbackProposal(null, START, END, START, null).amount() == null).isTrue();
        assertThat(InsBrokRules.clawbackProposal(d("100"), END, START, START, null).amount() == null).isTrue();
        assertThat(InsBrokRules.clawbackProposal(d("100"), START, START, START, null).note()).contains("no length");
    }
    @Test void aSuggestedAmountAlwaysPassesTheClawbackCheck() {
        for (int day = -10; day < 380; day += 17) {
            ClawbackProposal p = InsBrokRules.clawbackProposal(d("1234.56"), START, END, START.plusDays(day), d("100.00"));
            if (p.amount() != null) InsBrokRules.requireClawback(p.amount(), "Pro rata", d("100.00"), d("1234.56"));
        }
    }
    @Test void theServiceOnlyReadsIsScopedAndRefusesAVoidRow() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/insurancebrokerage/application/internal/InsBrokExpectedCommissionService.java"));
        String m = s.substring(s.indexOf("public InsBrokRules.ClawbackProposal clawbackProposal("), s.indexOf("A clawback entered by mistake"));
        assertThat(m).contains("requireVisible(tenantId, expectedId)");
        assertThat(m).contains("WHERE e.tenant_id = ? AND e.id = ?").contains("This expected commission is void").contains("InsBrokRules.clawbackAllowed((String) r.get(\"status\"), (String) r.get(\"policy_status\"))").contains("sastToday()");
        assertThat(m).doesNotContain("INSERT").doesNotContain("UPDATE").doesNotContain("history.record");
        assertThat(s.substring(s.lastIndexOf("@Transactional", s.indexOf("public InsBrokRules.ClawbackProposal clawbackProposal(")), s.indexOf("public InsBrokRules.ClawbackProposal clawbackProposal("))).contains("readOnly = true");
        String c = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/insurancebrokerage/api/InsBrokAgreementController.java"));
        String e = c.substring(c.indexOf("@GetMapping(\"/expected-commissions/{id}/clawback-proposal\")"), c.indexOf("@PostMapping(\"/expected-commissions/{id}/clawbacks\")"));
        assertThat(e).contains("INSURANCEBROKERAGE_MANAGE").doesNotContain("INSURANCEBROKERAGE_READ").contains("requireModule(\"insurancebrokerage\")").contains("no-store");
    }

    @Test void clawbacksAreAllowedWhileExpectedAndOnCancelledVoidRowsOnly() {
        assertThat(InsBrokRules.clawbackAllowed("EXPECTED", "ACTIVE")).isTrue();
        assertThat(InsBrokRules.clawbackAllowed("EXPECTED", "LAPSED")).isTrue();
        assertThat(InsBrokRules.clawbackAllowed("VOID", "CANCELLED")).isTrue();
        assertThat(InsBrokRules.clawbackAllowed("VOID", "ACTIVE")).isFalse();
        assertThat(InsBrokRules.clawbackAllowed("VOID", "EXPIRED")).isFalse();
        assertThat(InsBrokRules.clawbackAllowed("VOID", null)).isFalse();
        assertThat(InsBrokRules.clawbackAllowed(null, "CANCELLED")).isFalse();
    }
    @Test void bothTheRecordingAndTheSuggestionUseTheSameRuleAndStayInTheCompany() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/insurancebrokerage/application/internal/InsBrokExpectedCommissionService.java"));
        String add = s.substring(s.indexOf("public UUID addClawback("), s.indexOf("public InsBrokRules.ClawbackProposal clawbackProposal("));
        assertThat(add).contains("InsBrokRules.clawbackAllowed(").contains("WHERE e.tenant_id = ? AND e.id = ?").contains("p.tenant_id = e.tenant_id");
        assertThat(add.indexOf("clawbackAllowed(") < add.indexOf("INSERT INTO insbrok_clawbacks")).isTrue();
        assertThat(add.indexOf("requireClawback(") < add.indexOf("INSERT INTO insbrok_clawbacks")).isTrue();
        assertThat(count(s, "InsBrokRules.clawbackAllowed(") == 2).isTrue();
    }
    private static int count(String s, String w) { int n = 0, i = 0; while ((i = s.indexOf(w, i)) >= 0) { n++; i += w.length(); } return n; }
}
