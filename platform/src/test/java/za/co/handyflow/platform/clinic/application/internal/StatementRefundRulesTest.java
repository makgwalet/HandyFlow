package za.co.handyflow.platform.clinic.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Refunds on the patient statement (patch 1002): listed for information, no reason, totals untouched. */
class StatementRefundRulesTest {

    private static ClinicPatientRefundService.Refund r(String instant, String amount) {
        return new ClinicPatientRefundService.Refund(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), new BigDecimal(amount), "Private reason text", UUID.randomUUID(), instant == null ? null : Instant.parse(instant));
    }
    private static LocalDate d(String s) { return LocalDate.parse(s); }
    private static String read(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/clinic/application/internal/" + rel)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }

    @Test
    void onlyRefundsInThePeriodAreListedOldestFirst() {
        var all = List.of(r("2026-10-20T08:00:00Z", "30.00"), r("2026-09-01T08:00:00Z", "10.00"), r("2026-10-05T08:00:00Z", "20.00"), r("2026-12-01T08:00:00Z", "99.00"));
        var in = StatementRefundRules.inPeriod(all, d("2026-10-01"), d("2026-10-31"));
        assertThat(in.size() == 2).isTrue();
        assertThat(in.get(0).amount().toPlainString()).isEqualTo("20.00");
        assertThat(in.get(1).amount().toPlainString()).isEqualTo("30.00");
    }

    @Test
    void theFirstAndLastDaysOfThePeriodAreIncluded() {
        var all = List.of(r("2026-10-01T09:00:00Z", "1.00"), r("2026-10-31T09:00:00Z", "2.00"), r("2026-11-01T09:00:00Z", "3.00"), r("2026-09-30T09:00:00Z", "4.00"));
        assertThat(StatementRefundRules.inPeriod(all, d("2026-10-01"), d("2026-10-31")).size() == 2).isTrue();
    }

    @Test
    void theDayIsTheSouthAfricanDay() {
        // 22:30 UTC on 31 Oct is 00:30 on 1 Nov in South Africa
        var all = List.of(r("2026-10-31T22:30:00Z", "5.00"));
        assertThat(StatementRefundRules.inPeriod(all, d("2026-11-01"), d("2026-11-30")).size() == 1).isTrue();
        assertThat(StatementRefundRules.inPeriod(all, d("2026-10-01"), d("2026-10-31")).isEmpty()).isTrue();
    }

    @Test
    void anOpenEndMeansNoLimitOnThatSide() {
        var all = List.of(r("2026-01-01T08:00:00Z", "1.00"), r("2026-12-01T08:00:00Z", "2.00"));
        assertThat(StatementRefundRules.inPeriod(all, null, null).size() == 2).isTrue();
        assertThat(StatementRefundRules.inPeriod(all, d("2026-06-01"), null).size() == 1).isTrue();
        assertThat(StatementRefundRules.inPeriod(all, null, d("2026-06-01")).size() == 1).isTrue();
    }

    @Test
    void nothingGivesAnEmptyListAndATotalOfZero() {
        assertThat(StatementRefundRules.inPeriod(null, null, null).isEmpty()).isTrue();
        assertThat(StatementRefundRules.inPeriod(List.of(), null, null).isEmpty()).isTrue();
        assertThat(StatementRefundRules.total(List.of()).signum() == 0).isTrue();
    }

    @Test
    void aRefundWithNoTimeIsLeftOut() {
        assertThat(StatementRefundRules.inPeriod(List.of(r(null, "5.00"), r("2026-10-05T08:00:00Z", "6.00")), null, null).size() == 1).isTrue();
    }

    @Test
    void theTotalAddsEveryLineExactly() {
        var lines = StatementRefundRules.inPeriod(List.of(r("2026-10-05T08:00:00Z", "0.10"), r("2026-10-06T08:00:00Z", "0.20"), r("2026-10-07T08:00:00Z", "50.50")), null, null);
        assertThat(StatementRefundRules.total(lines).toPlainString()).isEqualTo("50.80");
    }

    @Test
    void aLineHoldsADateAndAnAmountOnly() {
        var lines = StatementRefundRules.inPeriod(List.of(r("2026-10-05T08:00:00Z", "5.00")), null, null);
        assertThat(lines.get(0).toString().contains("Private reason text")).isFalse();
        assertThat(StatementRefundRules.Line.class.getRecordComponents().length == 2).isTrue();
    }

    @Test
    void theStatementListsRefundsAfterThePaymentsAndLeavesTheTotalsAlone() throws Exception {
        String s = read("ClinicStatementOfAccountPdfService.java");
        int pay = s.indexOf("addPaymentsTable(document, statement, bold, regular);");
        int back = s.indexOf("addHandedBack(document, StatementRefundRules.inPeriod(refundService.forPatient(tenantId, patientId), from, to), bold, regular);");
        assertThat(pay > 0 && back > pay).isTrue();
        String m = s.substring(s.indexOf("private void addHandedBack("), s.indexOf("private void addTotalRow("));
        assertThat(m.contains("if (lines.isEmpty()) return;")).isTrue();
        assertThat(m.contains("not included in the totals above")).isTrue();
        assertThat(m.contains("reason")).isFalse();
        assertThat(m.contains("totalPaid")).isFalse();
        assertThat(m.contains("balance")).isFalse();
        String totals = s.substring(s.indexOf("addTotalRow(totals, \"Total patient portion\""), s.indexOf("doc.add(totals);"));
        assertThat(totals.contains("s.totalPaid()") && totals.contains("s.balance()") && !totals.contains("efund") ).isTrue();
    }
}
